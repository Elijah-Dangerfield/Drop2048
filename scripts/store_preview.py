#!/usr/bin/env python3
"""Cuts a recording of the store preview screen into the 20 second App Store preview.

  python3 -I scripts/store_preview.py take.mov audio.flac out.mp4 [--simulator]

How to make the recording is in docs/store/screenshots.md. Needs ffmpeg.
"""
import subprocess
import sys

# Seconds in the finished video.
SCENES = [(0, 2), (2, 8), (8, 14), (14, 20)]
# How much of a scene is on camera before it starts and after it ends.
HANDLE = 0.2
FADE = 0.2


def run(*args):
    return subprocess.run(args, check=True, capture_output=True).stdout


def scene_starts(take):
    """When each green card lifts, for the last four scenes in the recording."""
    times = [float(t) for t in run(
        "ffprobe", "-v", "error", "-select_streams", "v", "-show_entries", "frame=pts_time",
        "-of", "csv=p=0", take).decode().replace(",", " ").split()]
    raw = run("ffmpeg", "-v", "error", "-i", take, "-fps_mode", "passthrough",
              "-vf", "crop=iw:ih/4:0:ih/2,scale=4:4:flags=area", "-pix_fmt", "rgb24", "-f", "rawvideo", "-")
    frames = [raw[i:i + 48] for i in range(0, len(raw), 48)]
    green = [max(f[0::3]) < 90 and min(f[1::3]) > 190 and max(f[2::3]) < 90 for f in frames]
    runs, began = [], None
    for index, card in enumerate(green):
        if not card and began is None:
            began = index
        if card and began is not None:
            runs.append((times[began], times[index]))
            began = None
    shots = [r for r in runs if r[1] - r[0] > 2][-len(SCENES):]
    if len(shots) != len(SCENES):
        sys.exit(f"Found {len(shots)} scenes, expected {len(SCENES)}")
    for (start, end), (a, b) in zip(shots, SCENES):
        if abs(end - start - (b - a) - 2 * HANDLE) > 0.08:
            sys.exit(f"The scene at {start:.1f}s runs {end - start:.2f}s, expected {b - a + 2 * HANDLE:.2f}s")
    return [s for s, _ in shots]


def main():
    take, mix, out = sys.argv[1:4]
    # A simulator draws the camera cutout into its recording. A phone does not.
    cutout = "delogo=x=464:y=34:w=392:h=126," if "--simulator" in sys.argv else ""
    parts, joins, last = [], [], "s0"
    for i, (start, (a, b)) in enumerate(zip(scene_starts(take), SCENES)):
        head = 0 if i == 0 else FADE / 2
        tail = 0 if i == 3 else FADE / 2
        begin = start + HANDLE - head
        length = b - a + head + tail
        parts.append(
            f"[0:v]{cutout}trim={begin - 0.1:.4f}:{begin + length + 0.1:.4f},setpts=PTS-{begin:.4f}/TB,"
            f"fps=30:start_time=0:round=near,trim=0:{length:.4f},setpts=PTS-STARTPTS,"
            f"scale=886:1920:flags=lanczos:out_color_matrix=bt709:out_range=tv,setsar=1,format=yuv420p,settb=1/30[s{i}]")
        if i:
            joins.append(f"[{last}][s{i}]xfade=transition=fade:duration={FADE}:offset={a - FADE / 2:.4f}[x{i}]")
            last = f"x{i}"
    subprocess.run([
        "ffmpeg", "-v", "error", "-y", "-i", take, "-i", mix,
        "-filter_complex", ";".join(parts + joins), "-map", f"[{last}]", "-map", "1:a", "-t", "20",
        "-c:v", "libx264", "-pix_fmt", "yuv420p", "-profile:v", "high", "-level", "4.0", "-preset", "slow", "-b:v", "11M",
        "-maxrate", "12M", "-bufsize", "24M", "-r", "30",
        "-color_primaries", "bt709", "-color_trc", "bt709", "-colorspace", "bt709",
        "-c:a", "aac", "-b:a", "256k", "-ar", "48000", "-ac", "2", "-movflags", "+faststart", out], check=True)
    print(run("ffprobe", "-v", "error", "-show_entries",
              "stream=codec_name,profile,level,width,height,r_frame_rate,nb_frames,bit_rate,duration", "-of", "compact", out).decode())


if __name__ == "__main__":
    main()
