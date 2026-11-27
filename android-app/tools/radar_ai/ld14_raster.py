"""LD14 point-cloud rasterisation shared by training data and the Android app.

This module is the single source of truth for how three LD14 frames become the
256x256x3 model input. The Android side mirrors it in
app/src/main/java/com/smartcar/control/RadarRaster.kt; RadarRasterTest pins
both to the same pixels, so a change here must be made there too.

Spec (v2):
- Sensor at pixel (128, 128); 8 m maps to a 116 px radius (14.5 px per metre).
- Car frame: +x to the right, +y forward. A point at bearing b degrees
  (clockwise from the nose) and range r metres sits at x = r*sin(b), y = r*cos(b).
- Pixel: px = floor(128 + x*14.5 + 0.5), py = floor(128 - y*14.5 + 0.5).
- Each return lights a 3x3 block at full intensity (255, i.e. 1.0 as float).
  Every point has the same value: motion must be learned from how the three
  channels differ, never from brightness.
- Channel 0 = newest frame, 1 = previous, 2 = oldest.
- Returns at 0 m or beyond 8 m are dropped.
- Older frames are rotated into the newest frame's heading before they are
  drawn (ego-rotation compensation from the integrated IMU yaw rate).
"""
from __future__ import annotations

import math
from typing import Iterable

import numpy as np

IMAGE_SIZE = 256
CENTER = 128
RADIUS_PX = 116
MAX_RANGE_M = 8.0
PX_PER_M = RADIUS_PX / MAX_RANGE_M
SPLAT = 1  # 3x3 block


def to_pixel(x_m: float, y_m: float) -> tuple[int, int]:
    return (
        math.floor(CENTER + x_m * PX_PER_M + 0.5),
        math.floor(CENTER - y_m * PX_PER_M + 0.5),
    )


def draw_xy(canvas: np.ndarray, x_m: float, y_m: float, channel: int) -> None:
    """Draws one return given in car-frame metres."""
    if math.hypot(x_m, y_m) > MAX_RANGE_M:
        return
    px, py = to_pixel(x_m, y_m)
    for dy in range(-SPLAT, SPLAT + 1):
        for dx in range(-SPLAT, SPLAT + 1):
            qx, qy = px + dx, py + dy
            if 0 <= qx < IMAGE_SIZE and 0 <= qy < IMAGE_SIZE:
                canvas[qy, qx, channel] = 255


def rasterize_polar(frames: list[Iterable[tuple[float, float]]], yaw_correction_deg: list[float]) -> np.ndarray:
    """frames[0] is the newest; each item is (bearing_deg, distance_mm).

    yaw_correction_deg[k] is subtracted from every bearing of frame k, i.e. the
    vehicle yaw gained (clockwise, degrees) since frame k was captured.
    """
    canvas = np.zeros((IMAGE_SIZE, IMAGE_SIZE, 3), dtype=np.uint8)
    for channel, points in enumerate(frames[:3]):
        correction = yaw_correction_deg[channel] if channel < len(yaw_correction_deg) else 0.0
        for bearing_deg, distance_mm in points:
            if distance_mm <= 0 or distance_mm > MAX_RANGE_M * 1000:
                continue
            radians = math.radians(bearing_deg - correction)
            r = distance_mm / 1000.0
            draw_xy(canvas, r * math.sin(radians), r * math.cos(radians), channel)
    return canvas
