"""Replays real LD14 captures (radar-dataset/*.jsonl) through a TFLite model
exactly as the app does, and reports how often it raises a moving-obstacle alarm.

Real captures carry no labels, so this measures alarm rate, not accuracy: on a
scene where nothing moves, every alarm is a false one. Frames with detections
can be saved as images (with boxes) for a human to judge.

  tools\\radar_ai\\.venv-export\\Scripts\\python.exe tools\\radar_ai\\eval_real_ld14.py MODEL.tflite CAPTURE_DIR [--save-dir DIR]

v2 captures include ego_yaw_deg and get the same rotation compensation as the
app; v1 captures have none and are treated as if the car did not turn.
"""
from __future__ import annotations

import argparse
import json
from pathlib import Path

import numpy as np
from PIL import Image, ImageDraw

from eval_tflite import Interpreter, decode
from ld14_raster import rasterize_polar


def frames_from(path: Path):
    previous_id = None
    with path.open(encoding="utf-8") as handle:
        for line in handle:
            line = line.strip()
            if not line:
                continue
            record = json.loads(line)
            frame_id = record.get("frame_id")
            points = [(float(p[0]), float(p[1])) for p in record.get("points", []) if len(p) >= 2]
            # A gap in frame ids means dropped frames: restart the 3-frame window.
            gap = previous_id is not None and frame_id is not None and frame_id - previous_id not in (1, 2)
            previous_id = frame_id
            yield points, float(record.get("ego_yaw_deg", 0.0)), gap


def main() -> None:
    parser = argparse.ArgumentParser()
    parser.add_argument("model", type=Path)
    parser.add_argument("captures", type=Path)
    parser.add_argument("--threshold", type=float, default=0.45)
    parser.add_argument("--required-hits", type=int, default=2)
    parser.add_argument("--save-dir", type=Path)
    parser.add_argument("--save-limit", type=int, default=12)
    args = parser.parse_args()

    interpreter = Interpreter(model_path=str(args.model), num_threads=4)
    interpreter.allocate_tensors()
    inp, out = interpreter.get_input_details()[0], interpreter.get_output_details()[0]
    if args.save_dir:
        args.save_dir.mkdir(parents=True, exist_ok=True)

    total = with_detection = confirmed = saved = 0
    for path in sorted(args.captures.glob("*.jsonl")):
        window: list[tuple[list, float]] = []
        streak = file_total = file_detect = file_confirmed = 0
        for points, yaw, gap in frames_from(path):
            if gap:
                window.clear()
                streak = 0
            window.append((points, yaw))
            window = window[-3:]
            if len(window) < 3:
                continue
            newest_yaw = window[-1][1]
            frames = [window[2][0], window[1][0], window[0][0]]
            corrections = [newest_yaw - window[2][1], newest_yaw - window[1][1], newest_yaw - window[0][1]]
            canvas = rasterize_polar(frames, corrections)
            interpreter.set_tensor(inp["index"], (canvas.astype(np.float32) / 255.0)[None])
            interpreter.invoke()
            targets = decode(interpreter.get_tensor(out["index"])[0], args.threshold)
            file_total += 1
            if targets:
                file_detect += 1
                streak += 1
                if streak >= args.required_hits:
                    file_confirmed += 1
                if args.save_dir and saved < args.save_limit and file_detect % 15 == 1:
                    image = Image.fromarray(canvas, "RGB").resize((512, 512), Image.NEAREST)
                    draw = ImageDraw.Draw(image)
                    for cx, cy, w, h, score in targets:
                        draw.rectangle((2 * (cx - w / 2), 2 * (cy - h / 2), 2 * (cx + w / 2), 2 * (cy + h / 2)), outline=(255, 255, 0))
                        draw.text((2 * (cx + w / 2) + 3, 2 * (cy - h / 2)), f"{score:.2f}", fill=(255, 255, 0))
                    image.save(args.save_dir / f"{path.stem}_{file_total:05d}.png")
                    saved += 1
            else:
                streak = 0
        print(f"{path.name}: frames={file_total} with_detection={file_detect} ({file_detect / max(1, file_total):.1%}) "
              f"confirmed={file_confirmed} ({file_confirmed / max(1, file_total):.1%})")
        total += file_total
        with_detection += file_detect
        confirmed += file_confirmed
    print(f"TOTAL frames={total} with_detection={with_detection} ({with_detection / max(1, total):.1%}) "
          f"confirmed_alarms={confirmed} ({confirmed / max(1, total):.1%})")


if __name__ == "__main__":
    main()
