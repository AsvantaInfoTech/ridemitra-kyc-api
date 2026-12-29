package com.asvanta.ridemitra.kyc.web;

/** Tiny HTML pages. Only pass fixed text or server-validated values. */
final class Pages {

    private Pages() {
    }

    static String page(String title, String body) {
        return "<!doctype html><html><head><meta charset=\"utf-8\">"
                + "<meta name=\"viewport\" content=\"width=device-width,initial-scale=1\">"
                + "<title>" + title + "</title>"
                + "<style>body{font-family:sans-serif;max-width:420px;margin:40px auto;padding:0 20px}"
                + "button{width:100%;padding:14px;margin:6px 0;font-size:16px}</style></head>"
                + "<body><h2>" + title + "</h2>" + body + "</body></html>";
    }
}
