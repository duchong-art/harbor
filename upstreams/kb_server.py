"""知识库 MCP 上游：文档检索，配合 /admin/chaos 演示超时与熔断。"""
from mcp_lite import Server, serve

DOCS = [
    {"id": "D-001", "title": "熔断器模式指南", "snippet": "连续失败达到阈值后快速失败，冷却后半开探测。"},
    {"id": "D-002", "title": "令牌桶限流实践", "snippet": "容量决定突发上限，回填速率决定稳态吞吐。"},
    {"id": "D-003", "title": "MCP 协议要点", "snippet": "initialize 握手、tools/list 目录、tools/call 调用三段式。"},
]


def search_docs(args):
    q = (args or {}).get("query", "")
    hits = [d for d in DOCS if q and (q in d["title"] or q in d["snippet"])] or DOCS
    lines = "；".join(f"{d['id']}《{d['title']}》" for d in hits)
    return {"isError": False, "content": [{"type": "text", "text": f"检索「{q}」命中：{lines}（虚构数据）"}]}


server = Server("kb-upstream", 8803, {
    "search_docs": {
        "description": "按关键词检索内部文档",
        "schema": {"type": "object", "properties": {"query": {"type": "string"}}, "required": ["query"]},
        "handler": search_docs, "readOnly": True,
    },
})

if __name__ == "__main__":
    serve(server)
