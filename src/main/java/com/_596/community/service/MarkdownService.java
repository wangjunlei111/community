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
            .addAttributes("img", "src", "alt", "title")
            .addAttributes("a", "href", "title")
            .addProtocols("a", "href", "http", "https")
            .addEnforcedAttribute("a", "rel", "nofollow noopener noreferrer");

    public MarkdownService() {
        var extensions = List.of(TablesExtension.create());
        parser = Parser.builder().extensions(extensions).build();
        renderer = HtmlRenderer.builder().extensions(extensions).escapeHtml(true).sanitizeUrls(true).build();
    }

    // 仅放行站内生成的稳定图片地址，拒绝外部跟踪图片和任意协议。
    private org.jsoup.nodes.Document render(String source) {
        var raw = Jsoup.parseBodyFragment(renderer.render(parser.parse(source)));
        var doc = new org.jsoup.safety.Cleaner(allowed).clean(raw);
        doc.outputSettings().prettyPrint(false);
        for (var image : doc.select("img")) {
            if (!image.attr("src").matches("/media/[a-f0-9]{8}(-[a-f0-9]{4}){3}-[a-f0-9]{12}")) image.remove();
            else image.attr("loading","lazy");
        }
        return doc;
    }

    public String html(String source) { return render(source).body().html(); }

    public List<String> images(String source) {
        return render(source).select("img").stream().map(img -> img.attr("src").substring(7)).distinct().toList();
    }

    public String excerpt(String source, String keyword) {
        String text = Jsoup.parseBodyFragment(html(source)).text();
        if (text.length() <= 260) return text;
        String lower = text.toLowerCase(java.util.Locale.ROOT);
        int match = com._596.community.dto.FeedFilter.terms(keyword).stream()
                .mapToInt(lower::indexOf).filter(pos -> pos >= 0).min().orElse(-1);
        int start = Math.max(0, Math.min(match - 70, text.length() - 258));
        if (Character.isLowSurrogate(text.charAt(start))) start--;
        int end = Math.min(text.length(), start + 258);
        if (Character.isHighSurrogate(text.charAt(end - 1))) end--;
        return (start > 0 ? "…" : "") + text.substring(start, end) + (end < text.length() ? "…" : "");
    }
}
