package com._596.community.service;

import org.commonmark.ext.gfm.tables.TablesExtension;
import org.commonmark.parser.Parser;
import org.commonmark.renderer.html.HtmlRenderer;
import org.jsoup.Jsoup;
import org.jsoup.safety.Safelist;
import org.springframework.stereotype.Service;
import java.util.List;

@Service
public class MarkdownService {
    private final Parser parser;
    private final HtmlRenderer renderer;
    private final Safelist allowed = new Safelist()
            .addTags("p", "br", "hr", "strong", "em", "blockquote", "pre", "code", "ul", "ol", "li",
                    "h1", "h2", "h3", "h4", "h5", "h6", "table", "thead", "tbody", "tr", "th", "td", "a")
            .addAttributes("a", "href", "title")
            .addProtocols("a", "href", "http", "https")
            .addEnforcedAttribute("a", "rel", "nofollow noopener noreferrer");

    public MarkdownService() {
        var extensions = List.of(TablesExtension.create());
        parser = Parser.builder().extensions(extensions).build();
        renderer = HtmlRenderer.builder().extensions(extensions).escapeHtml(true).sanitizeUrls(true).build();
    }

    // 预览与详情页仅输出经过同一白名单的 HTML，图片沿用站内上传。
    public String html(String source) {
        String rendered = renderer.render(parser.parse(source));
        return Jsoup.clean(rendered, "", allowed, new org.jsoup.nodes.Document.OutputSettings().prettyPrint(false));
    }

    public String excerpt(String source, String keyword) {
        String text = Jsoup.parseBodyFragment(html(source)).text();
        if (text.length() <= 260) return text;
        int match = keyword == null || keyword.isEmpty() ? -1 :
                text.toLowerCase(java.util.Locale.ROOT).indexOf(keyword.toLowerCase(java.util.Locale.ROOT));
        int start = Math.max(0, Math.min(match - 70, text.length() - 258));
        if (Character.isLowSurrogate(text.charAt(start))) start--;
        int end = Math.min(text.length(), start + 258);
        if (Character.isHighSurrogate(text.charAt(end - 1))) end--;
        return (start > 0 ? "…" : "") + text.substring(start, end) + (end < text.length() ? "…" : "");
    }
}
