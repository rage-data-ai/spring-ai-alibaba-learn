#!/usr/bin/env python3
"""最小 stdio MCP：提供工具 echo_upper(text)。

AgentScope / MCP Java SDK 的 stdio 传输是「一行一条 JSON」（newline-delimited）。
"""
import json
import sys


def read_msg():
    line = sys.stdin.buffer.readline()
    if not line:
        return None
    line = line.strip()
    if not line:
        return read_msg()
    return json.loads(line.decode("utf-8"))


def send_msg(msg):
    raw = json.dumps(msg, ensure_ascii=False).encode("utf-8")
    sys.stdout.buffer.write(raw + b"\n")
    sys.stdout.buffer.flush()


def log(msg):
    sys.stderr.write(msg + "\n")
    sys.stderr.flush()


TOOLS = [
    {
        "name": "echo_upper",
        "description": "把输入文本转成大写后返回。参数 text 必填。",
        "inputSchema": {
            "type": "object",
            "properties": {"text": {"type": "string", "description": "要转换的文本"}},
            "required": ["text"],
        },
    }
]


def handle(msg):
    if msg is None:
        return
    if "id" not in msg:
        return

    method = msg.get("method")
    req_id = msg["id"]

    if method == "initialize":
        params = msg.get("params") or {}
        version = params.get("protocolVersion") or "2024-11-05"
        send_msg(
            {
                "jsonrpc": "2.0",
                "id": req_id,
                "result": {
                    "protocolVersion": version,
                    "capabilities": {"tools": {"listChanged": False}},
                    "serverInfo": {"name": "echo-mcp", "version": "0.2.0"},
                },
            }
        )
        return

    if method == "tools/list":
        send_msg({"jsonrpc": "2.0", "id": req_id, "result": {"tools": TOOLS}})
        return

    if method == "tools/call":
        params = msg.get("params") or {}
        name = params.get("name")
        args = params.get("arguments") or {}
        if isinstance(args, str):
            try:
                args = json.loads(args)
            except Exception:
                args = {}
        if not isinstance(args, dict):
            args = {}
        log("tools/call name=%s args=%s" % (name, args))
        if name != "echo_upper":
            send_msg(
                {
                    "jsonrpc": "2.0",
                    "id": req_id,
                    "result": {
                        "content": [{"type": "text", "text": "unknown tool: %s" % name}],
                        "isError": True,
                    },
                }
            )
            return
        text = args.get("text", "")
        out = str(text).upper()
        log("echo_upper %r -> %r" % (text, out))
        send_msg(
            {
                "jsonrpc": "2.0",
                "id": req_id,
                "result": {
                    "content": [{"type": "text", "text": out}],
                    "isError": False,
                },
            }
        )
        return

    if method == "ping":
        send_msg({"jsonrpc": "2.0", "id": req_id, "result": {}})
        return

    send_msg(
        {
            "jsonrpc": "2.0",
            "id": req_id,
            "error": {"code": -32601, "message": "Method not found: %s" % method},
        }
    )


def main():
    while True:
        msg = read_msg()
        if msg is None:
            break
        handle(msg)


if __name__ == "__main__":
    main()
