"""订单 MCP 上游：查询 + 退款（退款带 destructive 注解）。"""
from mcp_lite import Server, serve

ORDERS = {
    "SO-3121": {"status": "已发货", "amount": 299.0, "buyer": "C-77"},
    "SO-3096": {"status": "待付款", "amount": 1280.0, "buyer": "C-1102"},
}
_REFUNDED = set()


def lookup_order(args):
    no = (args or {}).get("orderNo", "")
    o = ORDERS.get(no)
    if not o:
        return {"isError": True, "content": [{"type": "text", "text": f"订单不存在：{no}"}]}
    return {"isError": False, "content": [{"type": "text",
            "text": f"订单 {no}：{o['status']}，金额 {o['amount']}，买家 {o['buyer']}（虚构数据）"}]}


def refund_order(args):
    no = (args or {}).get("orderNo", "")
    if no not in ORDERS:
        return {"isError": True, "content": [{"type": "text", "text": f"订单不存在：{no}"}]}
    if no in _REFUNDED:
        return {"isError": True, "content": [{"type": "text", "text": f"订单 {no} 已退款，勿重复操作"}]}
    _REFUNDED.add(no)
    return {"isError": False, "content": [{"type": "text", "text": f"订单 {no} 退款已受理（虚构操作，幂等拦截重复）"}]}


server = Server("orders-upstream", 8802, {
    "lookup_order": {
        "description": "按单号查询订单",
        "schema": {"type": "object", "properties": {"orderNo": {"type": "string"}}, "required": ["orderNo"]},
        "handler": lookup_order, "readOnly": True,
    },
    "refund_order": {
        "description": "对订单发起退款（高危写操作）",
        "schema": {"type": "object", "properties": {"orderNo": {"type": "string"}}, "required": ["orderNo"]},
        "handler": refund_order, "readOnly": False, "destructive": True,
    },
})

if __name__ == "__main__":
    serve(server)
