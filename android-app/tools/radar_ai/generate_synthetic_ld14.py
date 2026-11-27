"""Synthetic LD14 three-frame dataset for the moving-obstacle detector (v2).

Every image is drawn with ld14_raster (the same rules the Android app uses), so
the model sees exactly what it will see on the car:

- every return has the same intensity; the only motion cue is how the three
  temporal channels (0 = newest, 2 = oldest) differ;
- the car itself moves: static scenery shifts coherently between frames
  (forward/lateral ego translation plus a small residual rotation that the
  app's IMU yaw compensation cannot remove), and a moving obstacle is one that
  moves differently from that background;
- like a real 2D lidar, only the side of an object facing the sensor returns.

v1 drew static points dim and moving ones bright, which let the model detect
"bright" instead of "moving"; the app draws every point at 1.0, so v1 fired on
walls. Do not reintroduce per-class intensity.
"""
from __future__ import annotations

import argparse
import math
import random
import shutil
from pathlib import Path

import numpy as np
from PIL import Image, ImageDraw

from ld14_raster import IMAGE_SIZE, MAX_RANGE_M, draw_xy, to_pixel

RANGE_NOISE_M = 0.02          # LD14 single-return jitter (1 sigma)
FRAME_DROPOUT = 0.07          # chance a given return is missing in one frame


def visible_from_sensor(px: float, py: float, cx: float, cy: float) -> bool:
    """True when a surface point of a convex object faces the sensor at the origin."""
    normal_x, normal_y = px - cx, py - cy
    return normal_x * px + normal_y * py < 0.0


def static_scene(rng: random.Random) -> tuple[list[tuple[float, float]], tuple[float, float, float, float]]:
    """Returns the scene points and the room bounds (left, right, rear, front)."""
    points: list[tuple[float, float]] = []
    left, right = rng.uniform(-6.8, -1.6), rng.uniform(1.6, 6.8)
    rear, front = rng.uniform(-5.6, -1.8), rng.uniform(2.2, 7.5)
    spacing = 0.05
    for x in np.arange(left, right, spacing):
        if rng.random() > 0.08:
            points.append((float(x), front))
        if rng.random() > 0.12:
            points.append((float(x), rear))
    for y in np.arange(rear, front, spacing):
        if rng.random() > 0.10:
            points.append((left, float(y)))
        if rng.random() > 0.10:
            points.append((right, float(y)))
    # Pillars, furniture legs, boxes: static convex clutter.
    for _ in range(rng.randint(2, 7)):
        cx, cy = rng.uniform(left + .4, right - .4), rng.uniform(rear + .4, front - .4)
        if math.hypot(cx, cy) < 0.6:
            continue
        radius = rng.uniform(0.08, 0.55)
        for angle in np.linspace(0, math.tau, max(12, int(radius * 120)), endpoint=False):
            sx, sy = cx + math.cos(angle) * radius, cy + math.sin(angle) * radius
            if visible_from_sensor(sx, sy, cx, cy) and rng.random() > 0.1:
                points.append((sx, sy))
    return points, (left, right, rear, front)


def obstacle_outline(rng: random.Random, kind: str, width: float, depth: float) -> list[tuple[float, float]]:
    """Outline relative to the obstacle centre."""
    outline: list[tuple[float, float]] = []
    if kind == "legs":  # a walking person: two small circles
        for offset in (-width / 2 + 0.07, width / 2 - 0.07):
            for angle in np.linspace(0, math.tau, 18, endpoint=False):
                outline.append((offset + math.cos(angle) * 0.07, math.sin(angle) * 0.07))
    else:  # cart, robot, pet: an ellipse
        for angle in np.linspace(0, math.tau, rng.randint(40, 70), endpoint=False):
            outline.append((math.cos(angle) * width / 2, math.sin(angle) * depth / 2))
    return outline


def observe(
    canvas: np.ndarray,
    world_points: list[tuple[float, float]],
    channel: int,
    ego_offset: tuple[float, float],
    residual_rotation_deg: float,
    rng: random.Random,
) -> None:
    """Draws world points as seen from the car `channel` frames ago."""
    cos_r, sin_r = math.cos(math.radians(residual_rotation_deg)), math.sin(math.radians(residual_rotation_deg))
    for wx, wy in world_points:
        if rng.random() < FRAME_DROPOUT:
            continue
        # The car was at -ego_offset when this frame was taken.
        x, y = wx + ego_offset[0], wy + ego_offset[1]
        x, y = x * cos_r + y * sin_r, -x * sin_r + y * cos_r
        r = math.hypot(x, y)
        if r < 0.05:
            continue
        scale = (r + rng.gauss(0, RANGE_NOISE_M)) / r
        draw_xy(canvas, x * scale, y * scale, channel)


def generate_sample(index: int, output_root: Path, split: str, seed: int) -> None:
    rng = random.Random(seed + index * 7919)
    canvas = np.zeros((IMAGE_SIZE, IMAGE_SIZE, 3), dtype=np.uint8)

    # Ego motion per frame step (6 Hz LD14): 30% parked, otherwise driving.
    if rng.random() < 0.3:
        ego_step = (0.0, 0.0)
    else:
        ego_step = (rng.gauss(0, 0.03), rng.uniform(-0.05, 0.28))
    residual_step_deg = rng.gauss(0, 1.0)

    static_points, (room_left, room_right, room_rear, room_front) = static_scene(rng)
    for channel in range(3):
        offset = (ego_step[0] * channel, ego_step[1] * channel)
        observe(canvas, static_points, channel, offset, residual_step_deg * channel, rng)

    labels: list[str] = []
    mover_count = 0 if index % 5 == 0 else rng.randint(1, 2)
    for _ in range(mover_count):
        kind = "legs" if rng.random() < 0.4 else "body"
        width = rng.uniform(0.30, 0.45) if kind == "legs" else rng.uniform(0.25, 1.0)
        depth = 0.2 if kind == "legs" else rng.uniform(0.25, 1.1)
        # Inside the room only: a 2D lidar cannot see through walls.
        margin = max(width, depth) / 2 + 0.5
        if room_right - room_left < 2 * margin or room_front - room_rear < 2 * margin:
            continue
        cx = rng.uniform(room_left + margin, room_right - margin)
        cy = rng.uniform(room_rear + margin, room_front - margin)
        if math.hypot(cx, cy) < 0.9:
            continue
        # Own speed 0.6-2.7 m/s at 6 Hz, any direction.
        speed = rng.uniform(0.10, 0.45)
        heading = rng.uniform(0, math.tau)
        velocity = (math.cos(heading) * speed, math.sin(heading) * speed)
        outline = obstacle_outline(rng, kind, width, depth)
        for channel in range(3):
            centre = (cx - velocity[0] * channel, cy - velocity[1] * channel)
            # Only the facing side of the obstacle returns, judged from where the car was.
            car_x, car_y = -ego_step[0] * channel, -ego_step[1] * channel
            visible = [
                (centre[0] + ox, centre[1] + oy)
                for ox, oy in outline
                if visible_from_sensor(centre[0] + ox - car_x, centre[1] + oy - car_y, centre[0] - car_x, centre[1] - car_y)
            ]
            offset = (ego_step[0] * channel, ego_step[1] * channel)
            observe(canvas, visible, channel, offset, residual_step_deg * channel, rng)

        # Box around the obstacle in the newest frame.
        if math.hypot(cx, cy) + max(width, depth) / 2 > MAX_RANGE_M:
            continue
        x1, y1 = to_pixel(cx - width / 2, cy + depth / 2)
        x2, y2 = to_pixel(cx + width / 2, cy - depth / 2)
        padding = 3
        left, right = max(0, min(x1, x2) - padding), min(IMAGE_SIZE - 1, max(x1, x2) + padding)
        top, bottom = max(0, min(y1, y2) - padding), min(IMAGE_SIZE - 1, max(y1, y2) + padding)
        box_w, box_h = right - left, bottom - top
        if box_w > 2 and box_h > 2:
            labels.append(
                f"0 {(left + right) / 2 / IMAGE_SIZE:.6f} {(top + bottom) / 2 / IMAGE_SIZE:.6f} "
                f"{box_w / IMAGE_SIZE:.6f} {box_h / IMAGE_SIZE:.6f}"
            )

    # Sparse spurious returns (dust, glass, multipath), independent per frame.
    for _ in range(rng.randint(10, 45)):
        angle = rng.random() * math.tau
        radius = math.sqrt(rng.random()) * MAX_RANGE_M
        draw_xy(canvas, math.sin(angle) * radius, math.cos(angle) * radius, rng.randrange(3))

    image_path = output_root / "images" / split / f"ld14_{index:05d}.png"
    label_path = output_root / "labels" / split / f"ld14_{index:05d}.txt"
    Image.fromarray(canvas, "RGB").save(image_path, optimize=True)
    label_path.write_text("\n".join(labels), encoding="utf-8")


def make_preview(dataset_root: Path) -> None:
    images = sorted((dataset_root / "images" / "train").glob("*.png"))[:12]
    preview = Image.new("RGB", (IMAGE_SIZE * 4, IMAGE_SIZE * 3), (3, 7, 13))
    draw = ImageDraw.Draw(preview)
    for index, path in enumerate(images):
        image = Image.open(path).convert("RGB")
        x, y = (index % 4) * IMAGE_SIZE, (index // 4) * IMAGE_SIZE
        preview.paste(image, (x, y))
        label = (dataset_root / "labels" / "train" / f"{path.stem}.txt").read_text(encoding="utf-8").strip()
        for line in filter(None, label.splitlines()):
            _, bx, by, bw, bh = (float(v) for v in line.split())
            draw.rectangle(
                (x + (bx - bw / 2) * IMAGE_SIZE, y + (by - bh / 2) * IMAGE_SIZE,
                 x + (bx + bw / 2) * IMAGE_SIZE, y + (by + bh / 2) * IMAGE_SIZE),
                outline=(255, 255, 0),
            )
        draw.text((x + 5, y + 5), path.stem, fill=(0, 229, 255))
    preview.save(dataset_root / "synthetic_preview.png")


def main() -> None:
    parser = argparse.ArgumentParser()
    parser.add_argument("--output", type=Path, default=Path(__file__).parent / "dataset_v2")
    parser.add_argument("--train", type=int, default=1600)
    parser.add_argument("--val", type=int, default=320)
    parser.add_argument("--seed", type=int, default=20261122)
    args = parser.parse_args()
    for split in ("train", "val"):
        for kind in ("images", "labels"):
            folder = args.output / kind / split
            if folder.exists():
                shutil.rmtree(folder)
            folder.mkdir(parents=True)
    for index in range(args.train):
        generate_sample(index, args.output, "train", args.seed)
    for index in range(args.val):
        generate_sample(index + 100000, args.output, "val", args.seed + 1)
    yaml_path = args.output / "dataset.yaml"
    yaml_path.write_text(
        f"path: {args.output.resolve().as_posix()}\ntrain: images/train\nval: images/val\nnames:\n  0: moving_obstacle\n",
        encoding="utf-8",
    )
    make_preview(args.output)
    print(f"generated train={args.train} val={args.val} at {args.output.resolve()}")


if __name__ == "__main__":
    main()
