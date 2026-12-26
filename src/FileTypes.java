package com.butterflugel.texteditor;

import java.util.Locale;
import org.json.JSONArray;
import org.json.JSONObject;

final class FileTypes {
    static final String[] LANGS = {"txt", "html", "css", "js", "json", "md", "xml", "yaml", "php", "py",
            "java", "kt", "c", "cpp", "cs", "sh", "sql", "go", "rust", "ruby", "swift", "dart", "lua", "perl",
            "r", "scala", "groovy", "powershell", "bat", "ini", "make", "docker", "diff", "graphql", "proto",
            "elixir", "haskell", "clojure", "fsharp", "asm", "hcl"};

    static String extOf(String name) {
        if (name == null) return "";
        String n = name.toLowerCase(Locale.US);
        if (n.equals("dockerfile") || n.endsWith("/dockerfile")) return "docker";
        if (n.equals("makefile") || n.endsWith("/makefile")) return "make";
        int dot = n.lastIndexOf('.');
        if (dot < 0 || dot == n.length() - 1) return "";
        return n.substring(dot + 1);
    }

    static String detectType(String name, String content) {
        String ext = extOf(name);
        switch (ext) {
            case "htm": return "html";
            case "mjs": case "cjs": case "jsx": case "ts": case "tsx": return "js";
            case "yml": return "yaml";
            case "h": case "hpp": case "cc": case "cxx": return "cpp";
            case "kts": return "kt";
            case "rb": return "ruby";
            case "rs": return "rust";
            case "ps1": case "psm1": return "powershell";
            case "cmd": return "bat";
            case "toml": case "cfg": case "conf": case "properties": return "ini";
            case "markdown": return "md";
            case "svg": return "xml";
            case "gql": return "graphql";
            case "ex": case "exs": return "elixir";
            case "hs": return "haskell";
            case "clj": case "cljs": return "clojure";
            case "fs": case "fsx": return "fsharp";
            case "s": case "asm": return "asm";
            case "tf": case "tfvars": return "hcl";
            case "pl": case "pm": return "perl";
            case "pyw": return "py";
            case "bash": case "zsh": return "sh";
        }
        for (String lang : LANGS) if (lang.equals(ext)) return lang;
        if (ext.equals("txt") || ext.isEmpty()) return sniffType(content == null ? "" :
                content.substring(0, Math.min(content.length(), 8000)));
        return "txt";
    }

    static String sniffType(String t) {
        String s = t.trim().toLowerCase(Locale.US);
        if (s.isEmpty()) return "txt";
        if (s.startsWith("<") && !s.startsWith("<?xml") && s.matches("(?s).*<(!doctype html|html|head|body|div|span|table|thead|tbody|tr|td|th|p|ul|ol|li|a|h[1-6]|img|form|input|button|label|select|script|style|br|hr|meta|nav|section|header|footer|main|canvas|b|i|em|strong)[\\s/>].*")) return "html";
        if (s.startsWith("<?xml") || (s.startsWith("<") && s.contains("</"))) return "xml";
        if (s.startsWith("{") || s.startsWith("[")) {
            try { new JSONObject(t); return "json"; } catch (Exception ignored) {}
            try { new JSONArray(t); return "json"; } catch (Exception ignored) {}
        }
        if (s.startsWith("#!/bin/sh") || s.startsWith("#!/bin/bash") || s.startsWith("#!/usr/bin/env bash")) return "sh";
        if (s.startsWith("#!/usr/bin/env python") || s.contains("\ndef ") || s.startsWith("import ")
                && s.contains("print(")) return "py";
        if (s.contains("function ") || s.contains("const ") || s.contains("=>")) return "js";
        if (s.matches("(?s).*\\{[^}]*:[^}]*;.*\\}.*") && (s.contains("color") || s.contains("margin")
                || s.contains("padding") || s.contains("display"))) return "css";
        if (s.startsWith("# ") || s.contains("\n## ")) return "md";
        return "txt";
    }
}
