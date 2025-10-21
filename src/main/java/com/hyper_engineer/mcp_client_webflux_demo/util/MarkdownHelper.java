package com.hyper_engineer.mcp_client_webflux_demo.util;

import org.commonmark.node.Node;
import org.commonmark.parser.Parser;
import org.commonmark.renderer.html.HtmlRenderer;

/**
 * Simple helper to convert Markdown to HTML.
 * If you want HTML sanitization in the browser, keep DOMPurify there; this helper only converts Markdown -> HTML.
 */
public final class MarkdownHelper {

    private static final Parser PARSER = Parser.builder().build();
    private static final HtmlRenderer RENDERER = HtmlRenderer.builder().build();

    private MarkdownHelper() {}

    public static String toHTML(String markdown) {
        if (markdown == null) return "";
        Node document = PARSER.parse(markdown);
        return RENDERER.render(document);
    }
}