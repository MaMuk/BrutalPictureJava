# Brute Primitive

A primitive image reconstruction tool that approximates images using randomly placed triangles.

## Overview

This program uses a genetic algorithm approach to recreate target images by iteratively adding semi-transparent triangles. Each triangle is optimized through hill climbing to minimize the error between the current canvas and the target image.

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

## Requirements

- Java 8 or higher
- Input image named `input.png` in the same directory

## Output

- `output.png` - Final reconstructed image
- `output_N.png` - Intermediate results (if configured)
