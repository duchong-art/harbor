"""天气 MCP 上游：确定性虚构数据。"""
from mcp_lite import Server, serve

DATA = {
    "福州": {"temp": 21, "weather": "多云", "wind": "东南风 3 级"},
    "杭州": {"temp": 17, "weather": "小雨", "wind": "东北风 2 级"},
    "北京": {"temp": 3, "weather": "晴", "wind": "西北风 4 级"},
}


def get_weather(args):
    city = (args or {}).get("city", "")
    d = DATA.get(city)
    if not d:
        return {"isError": True, "content": [{"type": "text", "text": f"未收录城市：{city}"}]}
    return {"isError": False, "content": [{"type": "text",
            "text": f"{city}：{d['weather']}，{d['temp']}°C，{d['wind']}（虚构演示数据）"}]}


server = Server("weather-upstream", 8801, {
    "get_weather": {
        "description": "查询城市实时天气",
        "schema": {"type": "object", "properties": {"city": {"type": "string", "description": "城市名"}},
                   "required": ["city"]},
        "handler": get_weather,
        "readOnly": True,
    },
})

if __name__ == "__main__":
    serve(server)
