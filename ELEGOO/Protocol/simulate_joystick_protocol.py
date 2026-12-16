"""Offline illustration of the published ELEGOO joystick frames.

This script opens no sockets or serial ports and never addresses the car.
The speed 128 is an illustrative value, not an observed app output.
"""

import json

DIRECTIONS = {
    "forward": 1,
    "backward": 2,
    "left": 3,
    "right": 4,
    "left-forward": 5,
    "left-backward": 6,
    "right-forward": 7,
    "right-backward": 8,
    "release (Uno D1=9)": 9,
}


def esp32_forward(frame: str) -> str | None:
    """Model the factory sketch's complete-brace frame handling."""
    compact = frame.replace(" ", "")
    if not (compact.startswith("{") and compact.endswith("}")):
        return None
    return None if compact == "{Heartbeat}" else compact


for name, direction in DIRECTIONS.items():
    speed = 0 if direction == 9 else 128
    frame = json.dumps({"N": 102, "D1": direction, "D2": speed}, separators=(",", ":"))
    print(f"{name:24} TCP={frame:29} UART={esp32_forward(frame)}")

for event in ["release (documented clear)", "connection loss"]:
    frame = '{"N":100}'
    print(f"{event:24} TCP={'(none)' if event == 'connection loss' else frame:29} UART={frame}")

print(f"{'heartbeat reply':24} TCP={{Heartbeat}}                   UART={esp32_forward('{Heartbeat}')}")
