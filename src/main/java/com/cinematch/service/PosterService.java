package com.cinematch.service;

import com.cinematch.domain.Movie;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Draws a poster as an SVG image when no real poster is available. Each movie gets its own colour
 * (derived from its id), so the same movie always looks the same and rows don't look monotonous.
 */
@Service
public class PosterService {

    private static final int WIDTH = 300;
    private static final int HEIGHT = 450;

    public String placeholderSvg(Movie movie) {
        int hue = (int) Math.floorMod(movie.getId() * 47L, 360L);
        String top = hslToHex(hue, 0.55, 0.34);
        String bottom = hslToHex((hue + 40) % 360, 0.60, 0.11);

        String title = movie.getTitle();
        int fontSize = title.length() > 38 ? 24 : 30;
        int charsPerLine = fontSize == 24 ? 19 : 15;
        List<String> lines = wrap(title, charsPerLine, 5);
        int lineHeight = (int) (fontSize * 1.18);
        int firstLineY = 360 - (lines.size() - 1) * lineHeight;

        StringBuilder svg = new StringBuilder(1200);
        svg.append("<svg xmlns=\"http://www.w3.org/2000/svg\" width=\"").append(WIDTH).append("\" height=\"").append(HEIGHT)
                .append("\" viewBox=\"0 0 ").append(WIDTH).append(' ').append(HEIGHT).append("\">")
                .append("<defs><linearGradient id=\"g\" x1=\"0\" y1=\"0\" x2=\"0.6\" y2=\"1\">")
                .append("<stop offset=\"0\" stop-color=\"").append(top).append("\"/>")
                .append("<stop offset=\"1\" stop-color=\"").append(bottom).append("\"/>")
                .append("</linearGradient></defs>")
                .append("<rect width=\"").append(WIDTH).append("\" height=\"").append(HEIGHT).append("\" fill=\"url(#g)\"/>")
                .append("<circle cx=\"262\" cy=\"64\" r=\"120\" fill=\"#ffffff\" fill-opacity=\"0.06\"/>")
                .append("<circle cx=\"40\" cy=\"250\" r=\"70\" fill=\"#ffffff\" fill-opacity=\"0.04\"/>")
                .append("<text x=\"24\" y=\"46\" font-family=\"Segoe UI, system-ui, sans-serif\" font-size=\"13\" ")
                .append("letter-spacing=\"3\" fill=\"#ffffff\" fill-opacity=\"0.72\">")
                .append(escape(movie.getPrimaryGenre().toUpperCase(Locale.ROOT))).append("</text>");

        for (int i = 0; i < lines.size(); i++) {
            svg.append("<text x=\"24\" y=\"").append(firstLineY + i * lineHeight)
                    .append("\" font-family=\"Segoe UI, system-ui, sans-serif\" font-weight=\"700\" font-size=\"")
                    .append(fontSize).append("\" fill=\"#ffffff\">").append(escape(lines.get(i))).append("</text>");
        }
        svg.append("<rect x=\"24\" y=\"392\" width=\"36\" height=\"3\" fill=\"#ffffff\" fill-opacity=\"0.6\"/>");
        if (movie.getReleaseYear() != null) {
            svg.append("<text x=\"24\" y=\"424\" font-family=\"Segoe UI, system-ui, sans-serif\" font-size=\"16\" ")
                    .append("fill=\"#ffffff\" fill-opacity=\"0.78\">").append(movie.getReleaseYear()).append("</text>");
        }
        svg.append("</svg>");
        return svg.toString();
    }

    /** Greedy word wrap; the last line gets "…" if the title does not fit. */
    static List<String> wrap(String text, int maxChars, int maxLines) {
        List<String> lines = new ArrayList<>();
        StringBuilder line = new StringBuilder();
        String[] words = text.split("\\s+");
        for (int i = 0; i < words.length; i++) {
            String word = words[i];
            if (line.length() > 0 && line.length() + 1 + word.length() > maxChars) {
                lines.add(line.toString());
                line.setLength(0);
                if (lines.size() == maxLines) {
                    String last = lines.remove(lines.size() - 1);
                    lines.add(last.length() > maxChars - 1 ? last.substring(0, maxChars - 1) + "…" : last + "…");
                    return lines;
                }
            }
            if (line.length() > 0) {
                line.append(' ');
            }
            line.append(word);
        }
        if (line.length() > 0) {
            lines.add(line.toString());
        }
        return lines;
    }

    static String escape(String s) {
        StringBuilder out = new StringBuilder(s.length());
        for (char c : s.toCharArray()) {
            switch (c) {
                case '&' -> out.append("&amp;");
                case '<' -> out.append("&lt;");
                case '>' -> out.append("&gt;");
                case '"' -> out.append("&quot;");
                case '\'' -> out.append("&apos;");
                default -> out.append(c);
            }
        }
        return out.toString();
    }

    /** HSL colour → "#rrggbb" (SVG renderers handle hex colours everywhere). */
    static String hslToHex(int hue, double saturation, double lightness) {
        double c = (1 - Math.abs(2 * lightness - 1)) * saturation;
        double x = c * (1 - Math.abs((hue / 60.0) % 2 - 1));
        double m = lightness - c / 2;
        double r;
        double g;
        double b;
        if (hue < 60) { r = c; g = x; b = 0; }
        else if (hue < 120) { r = x; g = c; b = 0; }
        else if (hue < 180) { r = 0; g = c; b = x; }
        else if (hue < 240) { r = 0; g = x; b = c; }
        else if (hue < 300) { r = x; g = 0; b = c; }
        else { r = c; g = 0; b = x; }
        return String.format("#%02x%02x%02x",
                Math.round((r + m) * 255), Math.round((g + m) * 255), Math.round((b + m) * 255));
    }
}
