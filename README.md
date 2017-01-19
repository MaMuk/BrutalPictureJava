# Brute Primitive

A primitive image reconstruction tool that approximates images using randomly placed triangles.

## Overview

This program recreates an image by repeatedly adding semi-transparent triangles to a blank canvas. Instead of placing shapes blindly, it analyzes where the current reconstruction deviates most from the target and biases new candidates toward those high-error regions. Each generation begins with a batch of triangles proposed from this error map; each candidate is then nudged through a small hill-climbing search to refine its shape, followed by optimized color and alpha selection. The best-scoring triangle of the batch is committed to the canvas, steadily reducing the difference between the canvas and the target.
Over many iterations, the accumulated shapes approximate the image in a low-poly, mosaic-like style.
The project is inspired by Fogleman's [primitive](https://github.com/fogleman/primitive) but incorporates an error-map–based sampling strategy that steers new triangles toward regions where the current reconstruction deviates most from the target.

## Usage

```bash
javac Main.java
java Main [-i iterations] [--bg=color] [--intermediate=config]
```

### Options

- `-i <iterations>` - Number of triangles to add (default: 400)
- `--bg=<color>` - Background color:
  - `0` - Transparent background
  - `white` - White background
  - `black` - Black background
  - `#RRGGBB` - Custom hex color
  - `#RRGGBBAA` - Custom hex color with alpha
  - Default: average color of input image
- `--intermediate=<config>` - Intermediate save configuration:
  - Number (e.g., `100`) - Save every N iterations
  - File path (e.g., `intervals.txt`) - Load interval rules from file
- `--error-map` - Enable error map mode for intelligent triangle placement

### Interval Configuration File

Create a text file with rules for when to save intermediate results:

```
# Save every iteration for first 100
<100:1

# Save every 50 iterations between 100 and 2000
>100:50

# Save every 500 iterations after 2000
>2000:500
```

Rules are checked from most specific to least specific, ensuring only one rule applies at any iteration.

### Error Map Mode

When enabled with `--error-map`, the program uses an intelligent error-map analysis to suggest triangle placements instead of purely random generation. The system:

- Analyzes error patterns across the image using an 8×8 grid
- Samples 25 points per grid cell for accurate error measurement
- Identifies and targets the highest-error regions
- Maintains a history of the last 5 placements to prevent repetition
- Penalizes regions too close to recent placements
- Picks from the top 3 highest-error regions for variety
- Still applies hill climbing optimization to suggested triangles

This mode typically produces more consistent error reduction compared to the default random approach.

[![Video Preview](video_EMvRND_thumbnail.png)](video_EMvRND.webm)

## Requirements

- Java 8 or higher
- Input image named `input.png` in the same directory

## Output

- `output.png` - Final reconstructed image
- `output_N.png` - Intermediate results (if configured)
