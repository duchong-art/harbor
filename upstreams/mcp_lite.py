"""极简 MCP-over-HTTP 上游骨架（标准库实现，零依赖）。

支持：initialize / notifications/initialized / ping / tools/list / tools/call
故障注入：POST /admin/chaos {"slowMs": 5000}  让后续 tools/call 变慢
"""
import json
import threading
import time
import uuid
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer

_LOCK = threading.Lock()
_CHAOS = {"slowMs": 0}
_SESSIONS = set()


class Server:
    def __init__(self, name, port, tools):
        self.name = name
        self.port = port
        self.tools = tools  # name -> {description, schema, handler, destructive, readOnly}

    def call_tool(self, name, args):
        t = self.tools.get(name)
        if t is None:
            return {"isError": True, "content": [{"type": "text", "text": f"unknown tool {name}"}]}
        return t["handler"](args or {})


def make_handler(server: Server):
    class Handler(BaseHTTPRequestHandler):
        def log_message(self, *a):
            pass

        def _json(self, code, payload, headers=None):
            body = json.dumps(payload, ensure_ascii=False).encode("utf-8")
            self.send_response(code)
            self.send_header("Content-Type", "application/json")
            for k, v in (headers or {}).items():
                self.send_header(k, v)
            self.send_header("Content-Length", str(len(body)))
            self.end_headers()
            self.wfile.write(body)

        def do_POST(self):
            if self.path == "/admin/chaos":
                n = int(self.headers.get("Content-Length", 0))
                try:
                    body = json.loads(self.rfile.read(n) or b"{}")
                    _CHAOS["slowMs"] = int(body.get("slowMs", 0))
                    self._json(200, {"ok": True, "slowMs": _CHAOS["slowMs"]})
                except Exception as e:
                    self._json(400, {"ok": False, "error": str(e)})
                return

            n = int(self.headers.get("Content-Length", 0))
            try:
                req = json.loads(self.rfile.read(n) or b"{}")
            except Exception:
                self._json(400, {"jsonrpc": "2.0", "id": None,
                                 "error": {"code": -32700, "message": "parse error"}})
                return

            sid = self.headers.get("Mcp-Session-Id")
            method = req.get("method", "")
            params = req.get("params") or {}
            rid = req.get("id")

            if "id" not in req or rid is None:
                self._json(202, {}, {"Mcp-Session-Id": sid or ""})
                return

            if method == "initialize":
                new_sid = uuid.uuid4().hex
                _SESSIONS.add(new_sid)
                self._json(200, {
                    "jsonrpc": "2.0", "id": rid,
                    "result": {
                        "protocolVersion": "2025-03-26",
                        "capabilities": {"tools": {}},
                        "serverInfo": {"name": server.name, "version": "0.1.0"},
                    },
                }, {"Mcp-Session-Id": new_sid})
                return

            if method == "ping":
                self._json(200, {"jsonrpc": "2.0", "id": rid, "result": {}})
                return

            if method == "tools/list":
                tools = []
                for name, t in server.tools.items():
                    entry = {"name": name, "description": t["description"], "inputSchema": t["schema"]}
                    entry["annotations"] = {
                        "destructiveHint": bool(t.get("destructive")),
                        "readOnlyHint": bool(t.get("readOnly", True)),
                    }
                    tools.append(entry)
                self._json(200, {"jsonrpc": "2.0", "id": rid, "result": {"tools": tools}})
                return

            if method == "tools/call":
                slow = _CHAOS["slowMs"]
                if slow > 0:
                    time.sleep(slow / 1000.0)
                result = server.call_tool(params.get("name", ""), params.get("arguments"))
                self._json(200, {"jsonrpc": "2.0", "id": rid, "result": result})
                return

            self._json(200, {"jsonrpc": "2.0", "id": rid,
                             "error": {"code": -32601, "message": f"method not found: {method}"}})

        def do_GET(self):
            if self.path == "/health":
                self._json(200, {"ok": True, "server": server.name, "chaos": dict(_CHAOS)})
            else:
                self._json(404, {"ok": False})

    return Handler


def serve(server: Server):
    httpd = ThreadingHTTPServer(("127.0.0.1", server.port), make_handler(server))
    print(f"[{server.name}] MCP upstream on http://127.0.0.1:{server.port}/mcp", flush=True)
    httpd.serve_forever()
