package com.rustpay.bd;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

public class SmsParser {

    public static class Result {
        public String provider = "Unknown";
        public String trxId = null;
        public String amount = null;
        public String sender = null;
        public String raw = "";
        public String from = "";
    }

    public static Result parse(String from, String body) {
        Result r = new Result();
        r.raw = body == null ? "" : body;
        r.from = from == null ? "" : from;
        String hay = (r.from + " " + r.raw).toLowerCase();

        r.provider = detectProvider(hay);
        r.trxId = extractTrxId(r.raw);
        r.amount = extractAmount(r.raw);
        r.sender = extractSender(r.raw);
        return r;
    }

    private static String detectProvider(String hay) {
        if (hay.contains("bkash")) return "bKash";
        if (hay.contains("nagad")) return "Nagad";
        if (hay.contains("rocket") || hay.contains("dutch-bangla") || hay.contains("dbbl")) return "Rocket/DBBL";
        if (hay.contains("upay")) return "Upay";
        if (hay.contains("tap ")) return "Tap";
        if (hay.contains("cellfin")) return "CellFin";
        if (hay.contains("bank")) return "Bank";
        return "Unknown";
    }

    private static String extractTrxId(String text) {
        String[] patterns = new String[] {
            "(?i)(?:Trx\\.?\\s*ID|TrxID|Txn\\.?\\s*ID|TxnID|Transaction\\s*ID|Trx|Txn)\\s*[:#]?\\s*([A-Z0-9]{6,})",
            "(?i)(?:Ref\\.?\\s*(?:No\\.?|ID)?|Reference)\\s*[:#]?\\s*([A-Z0-9]{6,})"
        };
        for (String p : patterns) {
            Matcher m = Pattern.compile(p).matcher(text);
            if (m.find()) return m.group(1).trim();
        }
        // Fallback: look for common bKash/Nagad trx id shape (alnum 8-12, starts with letter/digit mix)
        Matcher m = Pattern.compile("\\b([A-Z0-9]{8,12})\\b").matcher(text);
        while (m.find()) {
            String cand = m.group(1);
            // avoid matching pure numbers (like phone/balance fragments)
            if (cand.matches(".*[A-Z].*") && cand.matches(".*[0-9].*")) return cand;
        }
        return null;
    }

    private static String extractAmount(String text) {
        String[] patterns = new String[] {
            "(?i)(?:Tk|BDT|৳)\\s*([0-9,]+(?:\\.[0-9]{1,2})?)",
            "(?i)([0-9,]+(?:\\.[0-9]{1,2})?)\\s*(?:Tk|BDT|৳)",
            "(?i)(?:received|sent|payment|amount|credited|debited|cash\\s*in|cash\\s*out)[^0-9]{0,15}(?:Tk|BDT|৳)?\\s*([0-9,]+(?:\\.[0-9]{1,2})?)"
        };
        for (String p : patterns) {
            Matcher m = Pattern.compile(p).matcher(text);
            if (m.find()) {
                String num = m.group(1).replace(",", "").trim();
                if (!num.isEmpty()) return num + " BDT";
            }
        }
        return null;
    }

    private static String extractSender(String text) {
        String[] patterns = new String[] {
            "(?i)from\\s*([0-9]{10,15})",
            "(?i)from\\s*([0-9*]{8,15})",
            "(?i)sender\\s*[:#]?\\s*([0-9]{10,15})"
        };
        for (String p : patterns) {
            Matcher m = Pattern.compile(p).matcher(text);
            if (m.find()) return m.group(1).trim();
        }
        return null;
    }

    public static String formatTelegramMessage(Result r) {
        StringBuilder sb = new StringBuilder();
        sb.append("💰 ").append(serifBold("Rust Pay — Payment SMS Received")).append("\n\n");
        sb.append(serifBold("Provider:")).append(" ").append(escape(r.provider)).append("\n");
        sb.append(serifBold("TrxID:")).append(" ").append(r.trxId != null ? escape(r.trxId) : serifBold("Not found")).append("\n");
        sb.append(serifBold("Amount:")).append(" ").append(r.amount != null ? escape(r.amount) : serifBold("Not found")).append("\n");
        if (r.sender != null) sb.append(serifBold("Sender:")).append(" ").append(escape(r.sender)).append("\n");
        sb.append(serifBold("From:")).append(" ").append(escape(r.from)).append("\n");
        sb.append("\n").append(serifBold("Message:")).append("\n").append(escape(r.raw));
        return sb.toString();
    }

    public static String escape(String s) {
        if (s == null) return "";
        return s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;");
    }

    public static String serifBold(String input) {
        if (input == null) return "";
        StringBuilder out = new StringBuilder();
        for (int i = 0; i < input.length(); i++) {
            char c = input.charAt(i);
            if (c >= 'A' && c <= 'Z') {
                out.appendCodePoint(0x1D400 + (c - 'A'));
            } else if (c >= 'a' && c <= 'z') {
                out.appendCodePoint(0x1D41A + (c - 'a'));
            } else if (c >= '0' && c <= '9') {
                out.appendCodePoint(0x1D7CE + (c - '0'));
            } else {
                out.append(c);
            }
        }
        return out.toString();
    }
}
