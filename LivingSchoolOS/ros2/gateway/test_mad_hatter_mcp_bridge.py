import json
import unittest

try:
    from .mad_hatter_mcp_bridge import RestrictedBridge
except ImportError:
    from mad_hatter_mcp_bridge import RestrictedBridge


class RestrictedBridgeTest(unittest.TestCase):
    def setUp(self):
        self.bridge = RestrictedBridge()

    def call(self, method, params=None):
        return self.bridge.call({"jsonrpc": "2.0", "id": 1, "method": method,
                                 "params": params or {}})

    def test_only_safe_tools_are_listed(self):
        names = {x["name"] for x in self.call("tools/list")["result"]["tools"]}
        self.assertEqual(names, {"set_expression", "set_interaction_state", "get_sensor_snapshot"})

    def test_expression_is_allowlisted(self):
        result = self.call("tools/call", {"name": "set_expression",
                                           "arguments": {"expression": "happy"}})
        self.assertTrue(result["result"]["ok"])
        denied = self.call("tools/call", {"name": "set_expression",
                                            "arguments": {"expression": "move_robot"}})
        self.assertIn("error", denied)

    def test_no_movement_tool_can_be_called(self):
        denied = self.call("tools/call", {"name": "motor_command", "arguments": {}})
        self.assertIn("error", denied)

    def test_sensor_snapshot_is_read_only(self):
        result = self.call("tools/call", {"name": "get_sensor_snapshot"})
        self.assertFalse(result["result"]["physical_movement"])


if __name__ == "__main__":
    unittest.main()
