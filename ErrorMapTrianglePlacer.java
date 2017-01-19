import java.awt.image.BufferedImage;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;

/**
 * Triangle placer that analyzes error distribution to suggest
 * triangle placement in regions with high-errors and tries to avoid repetition.
 */
public class ErrorMapTrianglePlacer {

    private static final int GRID_SIZE = 8;
    private static final int HISTORY_SIZE = 5;
    private static final int MIN_DISTANCE = 50;

    private final Random rand = new Random();
    private final int imageWidth;
    private final int imageHeight;

    private final List<Point> recentPlacements = new ArrayList<>();

    private static class Point {
        int x, y;

        Point(int x, int y) {
            this.x = x;
            this.y = y;
        }

        double distanceTo(Point other) {
            int dx = x - other.x;
            int dy = y - other.y;
            return Math.sqrt(dx * dx + dy * dy);
        }
    }

    public ErrorMapTrianglePlacer(int imageWidth, int imageHeight) {
        this.imageWidth = imageWidth;
        this.imageHeight = imageHeight;
    }

    /**
     * Compute error map across the image using a grid.
     */
    private double[][] computeErrorMap(BufferedImage canvas, BufferedImage target) {
        double[][] errorMap = new double[GRID_SIZE][GRID_SIZE];

        int cellWidth = imageWidth / GRID_SIZE;
        int cellHeight = imageHeight / GRID_SIZE;

        for (int gy = 0; gy < GRID_SIZE; gy++) {
            for (int gx = 0; gx < GRID_SIZE; gx++) {
                double totalError = 0;
                int samples = 0;

                int startX = gx * cellWidth;
                int startY = gy * cellHeight;
                int endX = Math.min(startX + cellWidth, imageWidth);
                int endY = Math.min(startY + cellHeight, imageHeight);

                // Sample 5x5 points within the cell
                for (int sy = 0; sy < 5; sy++) {
                    for (int sx = 0; sx < 5; sx++) {
                        int x = startX + (endX - startX) * sx / 5;
                        int y = startY + (endY - startY) * sy / 5;

                        if (x >= imageWidth)
                            x = imageWidth - 1;
                        if (y >= imageHeight)
                            y = imageHeight - 1;

                        int rgbCanvas = canvas.getRGB(x, y);
                        int rgbTarget = target.getRGB(x, y);

                        int rC = (rgbCanvas >> 16) & 0xFF, rT = (rgbTarget >> 16) & 0xFF;
                        int gC = (rgbCanvas >> 8) & 0xFF, gT = (rgbTarget >> 8) & 0xFF;
                        int bC = rgbCanvas & 0xFF, bT = rgbTarget & 0xFF;

                        int dr = rC - rT, dg = gC - gT, db = bC - bT;
                        totalError += Math.sqrt(dr * dr + dg * dg + db * db);
                        samples++;
                    }
                }

                errorMap[gy][gx] = totalError / samples;
            }
        }

        return errorMap;
    }

    /**
     * Find the highest-error region that's not too close to recent placements.
     */
    private Point findBestRegion(double[][] errorMap) {
        // Create a list of regions sorted by error
        List<RegionScore> regions = new ArrayList<>();

        int cellWidth = imageWidth / GRID_SIZE;
        int cellHeight = imageHeight / GRID_SIZE;

        for (int gy = 0; gy < GRID_SIZE; gy++) {
            for (int gx = 0; gx < GRID_SIZE; gx++) {
                int centerX = gx * cellWidth + cellWidth / 2;
                int centerY = gy * cellHeight + cellHeight / 2;

                // Clamp to image bounds
                centerX = Math.min(centerX, imageWidth - 1);
                centerY = Math.min(centerY, imageHeight - 1);

                Point center = new Point(centerX, centerY);
                double error = errorMap[gy][gx];

                // Penalize regions close to recent placements
                double penalty = 0;
                for (Point recent : recentPlacements) {
                    double dist = center.distanceTo(recent);
                    if (dist < MIN_DISTANCE) {
                        // Strong penalty for being too close
                        penalty += (MIN_DISTANCE - dist) / MIN_DISTANCE * error * 0.8;
                    }
                }

                double score = error - penalty;
                regions.add(new RegionScore(center, score));
            }
        }

        // Sort by score (highest first)
        regions.sort((a, b) -> Double.compare(b.score, a.score));

        // Pick from top 3 regions randomly to add some variety
        int topN = Math.min(3, regions.size());
        int choice = rand.nextInt(topN);

        return regions.get(choice).center;
    }

    private static class RegionScore {
        Point center;
        double score;

        RegionScore(Point center, double score) {
            this.center = center;
            this.score = score;
        }
    }

    /**
     * Suggest a triangle placement based on current error patterns.
     */
    public Main.Triangle suggestTriangle(BufferedImage canvas, BufferedImage target) {
        // Compute error map
        double[][] errorMap = computeErrorMap(canvas, target);

        // Find best region to place triangle
        Point center = findBestRegion(errorMap);

        // Add to history
        recentPlacements.add(center);
        if (recentPlacements.size() > HISTORY_SIZE) {
            recentPlacements.remove(0);
        }

        // Generate triangle around this center point
        Main.Triangle tri = new Main.Triangle();

        // Triangle size varies randomly up to 50% of the smaller image dimension
        int minDimension = Math.min(imageWidth, imageHeight);
        int maxSize = Math.max(20, minDimension / 2);
        int size = 20 + rand.nextInt(maxSize - 20 + 1);

        // Generate three vertices around the center
        for (int i = 0; i < 3; i++) {
            double angle = rand.nextDouble() * 2 * Math.PI;
            double radius = size * (0.2 + rand.nextDouble() * 0.8);

            int x = (int) (center.x + radius * Math.cos(angle));
            int y = (int) (center.y + radius * Math.sin(angle));

            // Clamp to image bounds
            x = Math.max(0, Math.min(imageWidth - 1, x));
            y = Math.max(0, Math.min(imageHeight - 1, y));

            if (i == 0) {
                tri.x1 = x;
                tri.y1 = y;
            } else if (i == 1) {
                tri.x2 = x;
                tri.y2 = y;
            } else {
                tri.x3 = x;
                tri.y3 = y;
            }
        }

        return tri;
    }
}
