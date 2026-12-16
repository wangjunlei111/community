// 只替换文本节点，搜索词和帖子正文均不会被当成 HTML。
(() => {
    const term = document.querySelector('[data-keyword]')?.dataset.keyword;
    if (!term) return;
    const pattern = new RegExp(Array.from(term, ch => '\\u{' + ch.codePointAt(0).toString(16) + '}').join(''), 'giu');
    document.querySelectorAll('.feed-card h3 a, .feed-card .feed-body, .feed-details summary').forEach(el => {
        const text = el.textContent;
        const result = document.createDocumentFragment();
        let start = 0;
        for (const match of text.matchAll(pattern)) {
            const mark = document.createElement('mark');
            mark.textContent = match[0];
            result.append(text.slice(start, match.index), mark);
            start = match.index + match[0].length;
        }
        if (start) {
            result.append(text.slice(start));
            el.replaceChildren(result);
        }
    });
})();
