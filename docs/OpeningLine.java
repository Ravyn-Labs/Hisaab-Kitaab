import java.awt.Font;
import java.awt.Shape;
import java.awt.font.*;
import java.awt.geom.*;
import java.nio.file.*;
import java.util.Locale;

/**
 * Run from the project folder: java docs/OpeningLine.java
 * Writes the two pictures Android shows by itself while the app is still starting: the line that runs along the mark, with the
 * same numbers as Line in OpeningUi.kt, and the caption as a shape, because Android takes a picture there and no text.
 */
public class OpeningLine {
    static final String CAPTION = "Offline and encrypted";
    static final double UNIT = 288 / 108.0 * .21375, SPEED = .43;
    static final int ROUNDS = 3, CLOSE = 250;
    static final double[][] PAGE = {{88, -82.25}, {24, -55.75}, {24, -20.25}, {-1, -20.25}, {-1, 19.75}, {24, 19.75}, {24, 82.25}, {88, 55.75}};

    static String n(double v) { String s = String.format(Locale.ROOT, "%.3f", v).replaceAll("0+$", "").replaceAll("\\.$", ""); return s.equals("-0") ? "0" : s; }
    static String animator(String property, double from, double to, int ms, int wait, String curve) {
        return "        <objectAnimator android:propertyName=\"" + property + "\" android:valueType=\"floatType\" android:valueFrom=\"" + n(from) + "\" android:valueTo=\"" + n(to) + "\" android:duration=\"" + ms + "\""
            + (wait > 0 ? " android:startOffset=\"" + wait + "\"" : "") + " android:interpolator=\"@android:" + curve + "\" />\n"; }

    public static void main(String[] a) throws Exception {
        double length = 0; for (int i = 0; i < PAGE.length; i++) { double[] p = PAGE[i], q = PAGE[(i + 1) % PAGE.length]; length += Math.hypot(p[0] - q[0], p[1] - q[1]); }
        int run = (int) Math.round(ROUNDS * length / SPEED); String slow = "interpolator/decelerate_cubic", even = "anim/linear_interpolator";
        StringBuilder shapes = new StringBuilder(), moves = new StringBuilder();
        for (int side : new int[] {-1, 1}) {
            String name = side < 0 ? "left" : "right", color = side < 0 ? "#FFFFFF" : "#F7CDD1"; StringBuilder d = new StringBuilder();
            for (double[] p : PAGE) d.append(d.length() == 0 ? "M" : " L").append(n(144 + side * p[0] * UNIT)).append(",").append(n(144 + p[1] * UNIT));
            shapes.append("        <path android:name=\"" + name + "\" android:pathData=\"" + d + " Z\" android:fillColor=\"" + color + "\" android:fillAlpha=\"0\" android:strokeColor=\"" + color + "\" android:strokeAlpha=\"0\" android:strokeWidth=\"" + n(5 * UNIT) + "\" android:strokeLineCap=\"round\" android:strokeLineJoin=\"round\" android:trimPathStart=\"" + n(1 - 20 / length) + "\" />\n");
            // The end of the line keeps an even pace. Its start falls back a little at first, so the line grows while it sets out.
            // If the app takes longer than the rounds, or animations are off, the line closes and the whole mark stands there.
            moves.append("    <target android:name=\"" + name + "\"><aapt:attr name=\"android:animation\"><set>\n"
                + animator("trimPathOffset", 0, ROUNDS, run, 0, even) + animator("trimPathStart", 1 - 20 / length, 1 - 150 / length, 500, 0, slow) + animator("strokeAlpha", 0, 1, 150, 0, even)
                + animator("trimPathStart", 1 - 150 / length, 0, CLOSE, run, slow) + animator("fillAlpha", 0, 1, CLOSE, run + 60, slow) + "    </set></aapt:attr></target>\n");
        }
        String head = "<?xml version=\"1.0\" encoding=\"utf-8\"?>\n<!-- Written by docs/OpeningLine.java. Change the numbers there and in OpeningUi.kt together. -->\n";
        Files.createDirectories(Path.of("app/src/main/res/drawable-v31"));
        Files.writeString(Path.of("app/src/main/res/drawable-v31/opening_line.xml"), head + "<animated-vector xmlns:android=\"http://schemas.android.com/apk/res/android\" xmlns:aapt=\"http://schemas.android.com/aapt\">\n    <aapt:attr name=\"android:drawable\"><vector android:width=\"288dp\" android:height=\"288dp\" android:viewportWidth=\"288\" android:viewportHeight=\"288\">\n" + shapes + "    </vector></aapt:attr>\n" + moves + "</animated-vector>\n");

        // 200 by 80 is the size Android gives this picture. The words stand low in it, near the foot of the screen.
        Font font = Font.createFont(Font.TRUETYPE_FONT, new java.io.File("app/src/main/res/font/anek_medium.ttf")).deriveFont(14.5f);
        Shape words = new TextLayout(CAPTION, font, new FontRenderContext(null, true, true)).getOutline(null); Rectangle2D box = words.getBounds2D();
        PathIterator i = words.getPathIterator(AffineTransform.getTranslateInstance(100 - box.getCenterX(), 66)); StringBuilder d = new StringBuilder(); double[] c = new double[6];
        for (; !i.isDone(); i.next()) { int kind = i.currentSegment(c); d.append("MLQCZ".charAt(kind)); for (int k = 0; k < new int[] {2, 2, 4, 6, 0}[kind]; k++) d.append(k == 0 ? "" : k % 2 == 1 ? "," : " ").append(n(Math.round(c[k] * 100) / 100.0)); }
        Files.writeString(Path.of("app/src/main/res/drawable/opening_caption.xml"), head + "<vector xmlns:android=\"http://schemas.android.com/apk/res/android\" android:width=\"200dp\" android:height=\"80dp\" android:viewportWidth=\"200\" android:viewportHeight=\"80\">\n    <!-- " + CAPTION + " -->\n    <path android:fillColor=\"#FFFFFF\" android:fillAlpha=\"0.92\" android:pathData=\"" + d + "\" />\n</vector>\n");
        System.out.printf(Locale.ROOT, "line %.1f long, %d ms for %d rounds, caption %.0f dp wide%n", length, run, ROUNDS, box.getWidth());
    }
}
