#!/usr/bin/env python3
"""Restricted MCP-style JSON-RPC bridge for the Mad Hatter ROS gateway.

Transport is stdin/stdout JSON-RPC so it can be hosted by the existing private
gateway. Only presentation-safe tools are exposed. There are deliberately no
shell, GPIO, servo, motor, filesystem, or arbitrary ROS service tools.
"""
import json
import sys
import time
from typing import Any

ALLOWED_TOOLS = {
    "set_expression": "presentation",
    "set_interaction_state": "presentation",
    "get_sensor_snapshot": "readonly",
}

EXPRESSIONS = {
    "neutral", "happy", "smile", "laugh", "confused", "surprised",
    "curious", "tired", "angry", "wink", "blink", "thinking",
}
STATES = {
    "idle", "listening", "transcribing", "thinking", "speaking",
    "interrupted", "searching", "sleeping", "recovering",
}


class RestrictedBridge:
    def __init__(self) -> None:
        self.expression = "neutral"
        self.expression_duration_ms = 0
        self.state = "idle"
        self.started_ms = int(time.monotonic() * 1000)

    def result(self, request_id: Any, value: Any) -> dict:
        return {"jsonrpc": "2.0", "id": request_id, "result": value}

    def error(self, request_id: Any, code: int, message: str) -> dict:
        return {"jsonrpc": "2.0", "id": request_id,
                "error": {"code": code, "message": message}}

    def call(self, request: dict) -> dict:
        request_id = request.get("id")
        if request.get("jsonrpc") != "2.0":
            return self.error(request_id, -32600, "invalid JSON-RPC request")
        method = request.get("method")
        params = request.get("params") or {}
        if method == "initialize":
            return self.result(request_id, {
                "protocolVersion": "2024-11-05",
                "capabilities": {"tools": {"listChanged": False}},
                "serverInfo": {"name": "living-school-mad-hatter", "version": "0.1"},
            })
        if method == "tools/list":
            return self.result(request_id, {"tools": [
                {"name": "set_expression", "description": "Set on-screen RoboEyes expression only.",
                 "inputSchema": {"type": "object", "properties": {
                     "expression": {"type": "string", "enum": sorted(EXPRESSIONS)},
                     "duration_ms": {"type": "integer", "minimum": 0, "maximum": 10000}},
                     "required": ["expression"]}},
                {"name": "set_interaction_state", "description": "Set presentation interaction state only.",
                 "inputSchema": {"type": "object", "properties": {
                     "state": {"type": "string", "enum": sorted(STATES)}},
                     "required": ["state"]}},
                {"name": "get_sensor_snapshot", "description": "Read-only simulated/telemetry snapshot.",
                 "inputSchema": {"type": "object", "properties": {}}},
            ]})
        if method != "tools/call":
            return self.error(request_id, -32601, "method not found")
        name = params.get("name")
        arguments = params.get("arguments") or {}
        if name not in ALLOWED_TOOLS:
            return self.error(request_id, -32602, "tool is not permitted")
        if name == "set_expression":
            expression = arguments.get("expression")
            if expression not in EXPRESSIONS:
                return self.error(request_id, -32602, "unsupported expression")
            duration = int(arguments.get("duration_ms", 1200))
            if duration < 0 or duration > 10000:
                return self.error(request_id, -32602, "duration out of range")
            self.expression = expression
            self.expression_duration_ms = duration
            return self.result(request_id, {"ok": True, "expression": expression,
                                            "duration_ms": duration, "physical_movement": False})
        if name == "set_interaction_state":
            state = arguments.get("state")
            if state not in STATES:
                return self.error(request_id, -32602, "unsupported state")
            self.state = state
            return self.result(request_id, {"ok": True, "state": state,
                                            "physical_movement": False})
        return self.result(request_id, {"state": self.state, "expression": self.expression,
                                        "expression_duration_ms": self.expression_duration_ms,
                                        "physical_movement": False,
                                        "uptime_ms": int(time.monotonic() * 1000) - self.started_ms})


def main() -> None:
    bridge = RestrictedBridge()
    for line in sys.stdin:
        try:
            request = json.loads(line)
            response = bridge.call(request)
        except Exception as exc:
            response = bridge.error(None, -32700, f"parse or dispatch error: {exc}")
        sys.stdout.write(json.dumps(response, separators=(",", ":")) + "\n")
        sys.stdout.flush()


if __name__ == "__main__":
    main()
