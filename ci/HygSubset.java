// Copyright 2026 Munim, Inc. Licensed under the Apache License, Version 2.0 (Apache-2.0).
// Cuts the HYG star database (CC BY-SA 4.0, https://codeberg.org/astronexus/hyg) down to the stars within a
// given distance of the Sun and the columns Starhold uses. Single-file Java program (JDK 11+):
//   java ci/HygSubset.java <hyg.csv> <out.csv> <maxDistPc>
// Writes a few statistics to stdout. The output keeps HYG's column names, so StarCsv parses either file.
import java.io.BufferedReader;
import java.io.BufferedWriter;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.List;

public class HygSubset {
    static final String[] WANT = {
        "id", "hip", "hd", "gl", "proper", "bayer", "flam", "con", "spect",
        "dist", "mag", "absmag", "ci", "x", "y", "z", "vx", "vy", "vz", "rv"
    };

    public static void main(String[] args) throws Exception {
        if (args.length < 3) {
            System.err.println("usage: java HygSubset.java <hyg.csv> <out.csv> <maxDistPc>");
            System.exit(2);
        }
        double maxDist = Double.parseDouble(args[2]);
        long read = 0, kept = 0, withRv = 0;
        try (BufferedReader in = Files.newBufferedReader(Paths.get(args[0]), StandardCharsets.UTF_8);
             BufferedWriter out = Files.newBufferedWriter(Paths.get(args[1]), StandardCharsets.UTF_8)) {
            String headerLine = in.readLine();
            if (headerLine == null) throw new IllegalStateException("empty input");
            if (headerLine.startsWith("﻿")) headerLine = headerLine.substring(1);
            List<String> header = split(headerLine);
            for (int i = 0; i < header.size(); i++) header.set(i, header.get(i).trim().toLowerCase());
            System.out.println("header: " + String.join(",", header));
            List<Integer> idx = new ArrayList<>();
            List<String> names = new ArrayList<>();
            for (String w : WANT) {
                int i = header.indexOf(w);
                if (i >= 0) { idx.add(i); names.add(w); } else System.out.println("missing column: " + w);
            }
            int iDist = header.indexOf("dist");
            int iRv = header.indexOf("rv");
            if (iDist < 0) throw new IllegalStateException("no dist column");
            out.write(String.join(",", names));
            out.write("\n");
            String line;
            while ((line = in.readLine()) != null) {
                if (line.isBlank()) continue;
                read++;
                List<String> f = split(line);
                double dist;
                try { dist = Double.parseDouble(f.get(iDist).trim()); } catch (Exception e) { continue; }
                if (dist < 0 || dist >= 100000.0 || dist > maxDist) continue;
                StringBuilder sb = new StringBuilder();
                for (int k = 0; k < idx.size(); k++) {
                    if (k > 0) sb.append(',');
                    int i = idx.get(k);
                    sb.append(quote(i < f.size() ? f.get(i) : ""));
                }
                out.write(sb.toString());
                out.write("\n");
                kept++;
                if (iRv >= 0 && iRv < f.size()) {
                    try { if (Double.parseDouble(f.get(iRv).trim()) != 0.0) withRv++; } catch (Exception ignored) { }
                }
            }
        }
        System.out.println("rows read: " + read);
        System.out.println("rows kept (dist <= " + maxDist + " pc): " + kept);
        System.out.println("kept with a radial velocity: " + withRv);
    }

    static String quote(String s) {
        if (s.indexOf(',') < 0 && s.indexOf('"') < 0) return s;
        return "\"" + s.replace("\"", "\"\"") + "\"";
    }

    static List<String> split(String line) {
        List<String> out = new ArrayList<>();
        StringBuilder sb = new StringBuilder();
        boolean quoted = false;
        for (int i = 0; i < line.length(); i++) {
            char c = line.charAt(i);
            if (quoted) {
                if (c == '"') {
                    if (i + 1 < line.length() && line.charAt(i + 1) == '"') { sb.append('"'); i++; }
                    else quoted = false;
                } else sb.append(c);
            } else if (c == '"') quoted = true;
            else if (c == ',') { out.add(sb.toString()); sb.setLength(0); }
            else if (c != '\r') sb.append(c);
        }
        out.add(sb.toString());
        return out;
    }
}
