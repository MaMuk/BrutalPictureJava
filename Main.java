import javax.imageio.ImageIO;
import java.awt.*;
import java.awt.geom.Path2D;
import java.awt.image.BufferedImage;
import java.io.File;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;

public class Main {

    static final Random RAND = new Random();
    static final int CANDIDATES_PER_ITERATION = 5; // Test multiple triangles per iteration
    static final int HILL_CLIMB_STEPS = 10; // Optimization steps per triangle
    static final int MUTATION_RANGE = 5; // Max pixel mutation per step

    public static void main(String[] args) throws Exception {
        // Parse command-line arguments
        int iterations = 400;
        String bgOption = null;
        String intermediateOption = null;
        boolean useErrorMap = false;

        for (int i = 0; i < args.length; i++) {
            if (args[i].equals("-i") && i + 1 < args.length) {
                iterations = Integer.parseInt(args[i + 1]);
                i++; // Skip next argument
            } else if (args[i].startsWith("--bg=")) {
                bgOption = args[i].substring(5); // Extract value after "--bg="
            } else if (args[i].startsWith("--intermediate=")) {
                intermediateOption = args[i].substring(15); // Extract value after "--intermediate="
            } else if (args[i].equals("--error-map") || args[i].equals("--nn")) {
                useErrorMap = true;
            }
        }

        BufferedImage target = ImageIO.read(new File("input.png"));
        int w = target.getWidth();
        int h = target.getHeight();

        // Determine background color and image type
        Color bgColor;
        int imageType;
        boolean useTransparent = false;

        if (bgOption == null) {
            // Default: use average color
            bgColor = computeAverageColor(target);
            imageType = BufferedImage.TYPE_INT_RGB;
        } else if (bgOption.equals("0")) {
            // Transparent background
            bgColor = new Color(0, 0, 0, 0);
            imageType = BufferedImage.TYPE_INT_ARGB;
            useTransparent = true;
        } else if (bgOption.equalsIgnoreCase("white")) {
            bgColor = Color.WHITE;
            imageType = BufferedImage.TYPE_INT_RGB;
        } else if (bgOption.equalsIgnoreCase("black")) {
            bgColor = Color.BLACK;
            imageType = BufferedImage.TYPE_INT_RGB;
        } else if (bgOption.startsWith("#")) {
            // Hex color (supports #RGB, #RRGGBB, #RRGGBBAA)
            bgColor = parseHexColor(bgOption);
            if (bgColor.getAlpha() < 255) {
                imageType = BufferedImage.TYPE_INT_ARGB;
                useTransparent = true;
            } else {
                imageType = BufferedImage.TYPE_INT_RGB;
            }
        } else {
            System.err.println("Invalid --bg option: " + bgOption);
            System.err.println("Valid options: 0 (transparent), white, black, #RRGGBB, #RRGGBBAA");
            return;
        }

        // Create canvas with specified background
        BufferedImage canvas = new BufferedImage(w, h, imageType);
        Graphics2D g = canvas.createGraphics();
        if (useTransparent) {
            // Clear to transparent
            g.setComposite(AlphaComposite.Clear);
            g.fillRect(0, 0, w, h);
            g.setComposite(AlphaComposite.SrcOver);
        }
        g.setColor(bgColor);
        g.fillRect(0, 0, w, h);
        g.dispose();

        // Parse intermediate save configuration
        IntermediateConfig intermediateConfig = parseIntermediateConfig(intermediateOption);

        // Initialize error map placer if enabled
        ErrorMapTrianglePlacer errorMapPlacer = null;
        if (useErrorMap) {
            errorMapPlacer = new ErrorMapTrianglePlacer(w, h);
            System.out.println("Error map mode enabled.");
        }

        double currentError = computeError(canvas, target);

        for (int i = 0; i < iterations; i++) {
            // Test multiple candidates and pick the best
            Triangle bestTri = null;
            Color bestColor = null;
            float bestAlpha = 0.5f;
            double bestError = currentError;

            for (int c = 0; c < CANDIDATES_PER_ITERATION; c++) {
                // Generate and optimize a candidate triangle
                Triangle tri;
                if (errorMapPlacer != null) {
                    // Use error map to suggest initial placement
                    tri = errorMapPlacer.suggestTriangle(canvas, target);
                } else {
                    // Use random placement
                    tri = Triangle.random(w, h);
                }
                tri = optimizeTriangle(canvas, target, tri, currentError);

                // Compute optimal color for this triangle
                Color color = computeOptimalColor(target, tri);

                // Find best alpha for this triangle
                float alpha = optimizeAlpha(canvas, target, tri, color, currentError);

                // Test this candidate
                BufferedImage temp = deepCopy(canvas);
                drawTriangle(temp, tri, color, alpha);
                double newError = computeError(temp, target);

                if (newError < bestError) {
                    bestError = newError;
                    bestTri = tri;
                    bestColor = color;
                    bestAlpha = alpha;
                }
            }

            // Apply the best triangle found
            if (bestTri != null) {
                drawTriangle(canvas, bestTri, bestColor, bestAlpha);
                currentError = bestError;
                System.out.printf("Iteration %d/%d - Error: %.2f (improved)\n",
                        i + 1, iterations, currentError);
            } else {
                System.out.printf("Iteration %d/%d - Error: %.2f (no improvement)\n",
                        i + 1, iterations, currentError);
            }

            // Save intermediate results based on configuration
            if (intermediateConfig.shouldSave(i + 1)) {
                ImageIO.write(canvas, "png", new File("output_" + (i + 1) + ".png"));
            }
        }

        ImageIO.write(canvas, "png", new File("output.png"));
        System.out.println("Done.");
    }

    /** Parse intermediate save configuration from option string */
    static IntermediateConfig parseIntermediateConfig(String option) throws Exception {
        if (option == null) {
            // Default: save every 100 iterations
            return new IntermediateConfig(100);
        }

        // Check if it's a simple number
        try {
            int interval = Integer.parseInt(option);
            return new IntermediateConfig(interval);
        } catch (NumberFormatException e) {
            // It's a file path, read the configuration
            return IntermediateConfig.fromFile(option);
        }
    }

    /** Configuration for when to save intermediate results */
    static class IntermediateConfig {
        private Integer simpleInterval;
        private List<IntervalRule> rules;

        // Simple interval constructor
        IntermediateConfig(int interval) {
            this.simpleInterval = interval;
            this.rules = null;
        }

        // Rule-based constructor
        IntermediateConfig(List<IntervalRule> rules) {
            this.simpleInterval = null;
            this.rules = rules;
        }

        boolean shouldSave(int iteration) {
            if (simpleInterval != null) {
                return iteration % simpleInterval == 0;
            }

            // Check rules in reverse order so more specific rules (higher thresholds for >)
            // are checked first
            for (int i = rules.size() - 1; i >= 0; i--) {
                IntervalRule rule = rules.get(i);
                if (rule.matches(iteration)) {
                    return iteration % rule.interval == 0;
                }
            }

            return false;
        }

        static IntermediateConfig fromFile(String filePath) throws Exception {
            List<IntervalRule> rules = new ArrayList<>();
            java.io.BufferedReader reader = new java.io.BufferedReader(new java.io.FileReader(filePath));
            String line;

            while ((line = reader.readLine()) != null) {
                line = line.trim();

                // Skip empty lines and comments
                if (line.isEmpty() || line.startsWith("#") || line.startsWith("//")) {
                    continue;
                }

                // Parse rule: <100:1 or >100:50
                if (line.contains(":")) {
                    String[] parts = line.split(":");
                    if (parts.length != 2) {
                        reader.close();
                        throw new IllegalArgumentException("Invalid rule format: " + line);
                    }

                    String condition = parts[0].trim();
                    int interval = Integer.parseInt(parts[1].trim());

                    if (condition.startsWith("<")) {
                        int threshold = Integer.parseInt(condition.substring(1).trim());
                        rules.add(new IntervalRule(true, threshold, interval));
                    } else if (condition.startsWith(">")) {
                        int threshold = Integer.parseInt(condition.substring(1).trim());
                        rules.add(new IntervalRule(false, threshold, interval));
                    } else {
                        reader.close();
                        throw new IllegalArgumentException("Invalid condition: " + condition);
                    }
                }
            }

            reader.close();

            if (rules.isEmpty()) {
                throw new IllegalArgumentException("No valid rules found in file: " + filePath);
            }

            return new IntermediateConfig(rules);
        }
    }

    /** Rule for conditional intermediate saving */
    static class IntervalRule {
        boolean isLessThan;
        int threshold;
        int interval;

        IntervalRule(boolean isLessThan, int threshold, int interval) {
            this.isLessThan = isLessThan;
            this.threshold = threshold;
            this.interval = interval;
        }

        boolean matches(int iteration) {
            if (isLessThan) {
                return iteration < threshold;
            } else {
                return iteration >= threshold;
            }
        }
    }

    /** Parse hex color string (#RGB, #RRGGBB, or #RRGGBBAA) */
    static Color parseHexColor(String hex) {
        hex = hex.substring(1); // Remove '#'

        if (hex.length() == 3) {
            // #RGB -> #RRGGBB
            int r = Integer.parseInt(hex.substring(0, 1), 16) * 17;
            int g = Integer.parseInt(hex.substring(1, 2), 16) * 17;
            int b = Integer.parseInt(hex.substring(2, 3), 16) * 17;
            return new Color(r, g, b);
        } else if (hex.length() == 6) {
            // #RRGGBB
            int r = Integer.parseInt(hex.substring(0, 2), 16);
            int g = Integer.parseInt(hex.substring(2, 4), 16);
            int b = Integer.parseInt(hex.substring(4, 6), 16);
            return new Color(r, g, b);
        } else if (hex.length() == 8) {
            // #RRGGBBAA
            int r = Integer.parseInt(hex.substring(0, 2), 16);
            int g = Integer.parseInt(hex.substring(2, 4), 16);
            int b = Integer.parseInt(hex.substring(4, 6), 16);
            int a = Integer.parseInt(hex.substring(6, 8), 16);
            return new Color(r, g, b, a);
        } else {
            throw new IllegalArgumentException("Invalid hex color: #" + hex);
        }
    }

    /** Compute average color of entire image */
    static Color computeAverageColor(BufferedImage img) {
        long sumR = 0, sumG = 0, sumB = 0;
        int w = img.getWidth();
        int h = img.getHeight();
        int count = w * h;

        for (int y = 0; y < h; y++) {
            for (int x = 0; x < w; x++) {
                int rgb = img.getRGB(x, y);
                sumR += (rgb >> 16) & 0xFF;
                sumG += (rgb >> 8) & 0xFF;
                sumB += rgb & 0xFF;
            }
        }

        return new Color((int) (sumR / count), (int) (sumG / count), (int) (sumB / count));
    }

    /** Optimize triangle shape using hill climbing */
    static Triangle optimizeTriangle(BufferedImage canvas, BufferedImage target,
            Triangle tri, double currentError) {
        Triangle best = tri.copy();
        Color color = computeOptimalColor(target, best);

        // Use partial error for faster hill climbing
        double bestError = computePartialError(canvas, target, best, color, 0.5f);

        for (int step = 0; step < HILL_CLIMB_STEPS; step++) {
            // Mutate one random vertex
            Triangle mutated = best.copy();
            int vertex = RAND.nextInt(3);

            switch (vertex) {
                case 0:
                    mutated.x1 += RAND.nextInt(MUTATION_RANGE * 2) - MUTATION_RANGE;
                    mutated.y1 += RAND.nextInt(MUTATION_RANGE * 2) - MUTATION_RANGE;
                    mutated.x1 = Math.max(0, Math.min(canvas.getWidth() - 1, mutated.x1));
                    mutated.y1 = Math.max(0, Math.min(canvas.getHeight() - 1, mutated.y1));
                    break;
                case 1:
                    mutated.x2 += RAND.nextInt(MUTATION_RANGE * 2) - MUTATION_RANGE;
                    mutated.y2 += RAND.nextInt(MUTATION_RANGE * 2) - MUTATION_RANGE;
                    mutated.x2 = Math.max(0, Math.min(canvas.getWidth() - 1, mutated.x2));
                    mutated.y2 = Math.max(0, Math.min(canvas.getHeight() - 1, mutated.y2));
                    break;
                case 2:
                    mutated.x3 += RAND.nextInt(MUTATION_RANGE * 2) - MUTATION_RANGE;
                    mutated.y3 += RAND.nextInt(MUTATION_RANGE * 2) - MUTATION_RANGE;
                    mutated.x3 = Math.max(0, Math.min(canvas.getWidth() - 1, mutated.x3));
                    mutated.y3 = Math.max(0, Math.min(canvas.getHeight() - 1, mutated.y3));
                    break;
            }

            // Test mutated triangle using partial error
            Color mutatedColor = computeOptimalColor(target, mutated);
            double mutatedError = computePartialError(canvas, target, mutated, mutatedColor, 0.5f);

            if (mutatedError < bestError) {
                best = mutated;
                bestError = mutatedError;
            }
        }

        return best;
    }

    /** Compute optimal color by sampling key points in triangle */
    static Color computeOptimalColor(BufferedImage target, Triangle tri) {
        // Sample at vertices and center for speed
        int cx = (tri.x1 + tri.x2 + tri.x3) / 3;
        int cy = (tri.y1 + tri.y2 + tri.y3) / 3;

        // Clamp all points to image bounds
        int x1 = Math.max(0, Math.min(target.getWidth() - 1, tri.x1));
        int y1 = Math.max(0, Math.min(target.getHeight() - 1, tri.y1));
        int x2 = Math.max(0, Math.min(target.getWidth() - 1, tri.x2));
        int y2 = Math.max(0, Math.min(target.getHeight() - 1, tri.y2));
        int x3 = Math.max(0, Math.min(target.getWidth() - 1, tri.x3));
        int y3 = Math.max(0, Math.min(target.getHeight() - 1, tri.y3));
        cx = Math.max(0, Math.min(target.getWidth() - 1, cx));
        cy = Math.max(0, Math.min(target.getHeight() - 1, cy));

        // Sample 4 points: 3 vertices + center
        int rgb1 = target.getRGB(x1, y1);
        int rgb2 = target.getRGB(x2, y2);
        int rgb3 = target.getRGB(x3, y3);
        int rgbC = target.getRGB(cx, cy);

        int r = ((rgb1 >> 16) & 0xFF) + ((rgb2 >> 16) & 0xFF) + ((rgb3 >> 16) & 0xFF) + ((rgbC >> 16) & 0xFF);
        int g = ((rgb1 >> 8) & 0xFF) + ((rgb2 >> 8) & 0xFF) + ((rgb3 >> 8) & 0xFF) + ((rgbC >> 8) & 0xFF);
        int b = (rgb1 & 0xFF) + (rgb2 & 0xFF) + (rgb3 & 0xFF) + (rgbC & 0xFF);

        return new Color(r / 4, g / 4, b / 4);
    }

    /** Find optimal alpha value for a triangle */
    static float optimizeAlpha(BufferedImage canvas, BufferedImage target,
            Triangle tri, Color color, double currentError) {
        float[] alphas = { 0.4f, 0.6f, 0.8f };
        float bestAlpha = 0.6f;
        double bestError = currentError;

        for (float alpha : alphas) {
            double error = computePartialError(canvas, target, tri, color, alpha);

            if (error < bestError) {
                bestError = error;
                bestAlpha = alpha;
            }
        }

        return bestAlpha;
    }

    /** Compute error only in the bounding box of the triangle (much faster) */
    static double computePartialError(BufferedImage canvas, BufferedImage target,
            Triangle tri, Color color, float alpha) {
        // Get bounding box
        int minX = Math.max(0, Math.min(Math.min(tri.x1, tri.x2), tri.x3));
        int maxX = Math.min(canvas.getWidth() - 1, Math.max(Math.max(tri.x1, tri.x2), tri.x3));
        int minY = Math.max(0, Math.min(Math.min(tri.y1, tri.y2), tri.y3));
        int maxY = Math.min(canvas.getHeight() - 1, Math.max(Math.max(tri.y1, tri.y2), tri.y3));

        // Create a small temp image just for the bounding box
        BufferedImage temp = new BufferedImage(maxX - minX + 1, maxY - minY + 1, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = temp.createGraphics();
        g.drawImage(canvas, 0, 0, temp.getWidth(), temp.getHeight(),
                minX, minY, maxX + 1, maxY + 1, null);

        // Draw triangle on temp (offset by bounding box)
        g.setComposite(AlphaComposite.SrcOver.derive(alpha));
        g.setColor(color);
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);

        Path2D path = new Path2D.Double();
        path.moveTo(tri.x1 - minX, tri.y1 - minY);
        path.lineTo(tri.x2 - minX, tri.y2 - minY);
        path.lineTo(tri.x3 - minX, tri.y3 - minY);
        path.closePath();
        g.fill(path);
        g.dispose();

        // Compute error only in bounding box
        double err = 0;
        for (int y = 0; y < temp.getHeight(); y++) {
            for (int x = 0; x < temp.getWidth(); x++) {
                int rgbA = temp.getRGB(x, y);
                int rgbB = target.getRGB(minX + x, minY + y);
                int rA = (rgbA >> 16) & 0xFF, rB = (rgbB >> 16) & 0xFF;
                int gA = (rgbA >> 8) & 0xFF, gB = (rgbB >> 8) & 0xFF;
                int bA = rgbA & 0xFF, bB = rgbB & 0xFF;

                int dr = rA - rB, dg = gA - gB, db = bA - bB;
                err += dr * dr + dg * dg + db * db;
            }
        }

        return err;
    }

    static void drawTriangle(BufferedImage img, Triangle t, Color c, float alpha) {
        Graphics2D g = img.createGraphics();
        g.setComposite(AlphaComposite.SrcOver.derive(alpha));
        g.setColor(c);
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);

        Path2D path = new Path2D.Double();
        path.moveTo(t.x1, t.y1);
        path.lineTo(t.x2, t.y2);
        path.lineTo(t.x3, t.y3);
        path.closePath();

        g.fill(path);
        g.dispose();
    }

    /** Simple squared-difference error metric. */
    static double computeError(BufferedImage a, BufferedImage b) {
        double err = 0;
        int w = a.getWidth();
        int h = a.getHeight();
        for (int y = 0; y < h; y++) {
            for (int x = 0; x < w; x++) {
                int rgbA = a.getRGB(x, y);
                int rgbB = b.getRGB(x, y);
                int rA = (rgbA >> 16) & 0xFF, rB = (rgbB >> 16) & 0xFF;
                int gA = (rgbA >> 8) & 0xFF, gB = (rgbB >> 8) & 0xFF;
                int bA = rgbA & 0xFF, bB = rgbB & 0xFF;

                int dr = rA - rB, dg = gA - gB, db = bA - bB;
                err += dr * dr + dg * dg + db * db;
            }
        }
        return err;
    }

    static BufferedImage deepCopy(BufferedImage bi) {
        BufferedImage copy = new BufferedImage(bi.getWidth(), bi.getHeight(), bi.getType());
        Graphics g = copy.getGraphics();
        g.drawImage(bi, 0, 0, null);
        g.dispose();
        return copy;
    }

    // -------- Triangle Helper --------
    static class Triangle {
        int x1, y1, x2, y2, x3, y3;

        static Triangle random(int w, int h) {
            Triangle t = new Triangle();
            t.x1 = RAND.nextInt(w);
            t.y1 = RAND.nextInt(h);
            t.x2 = RAND.nextInt(w);
            t.y2 = RAND.nextInt(h);
            t.x3 = RAND.nextInt(w);
            t.y3 = RAND.nextInt(h);
            return t;
        }

        Triangle copy() {
            Triangle t = new Triangle();
            t.x1 = this.x1;
            t.y1 = this.y1;
            t.x2 = this.x2;
            t.y2 = this.y2;
            t.x3 = this.x3;
            t.y3 = this.y3;
            return t;
        }
    }
}
