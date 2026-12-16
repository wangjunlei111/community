$(function () {
    const field = document.getElementById('description');
    const preview = $('#md-preview');
    const toggle = $('#md-toggle');
    let live = false;
    let timer, pending;

    function refresh() {
        clearTimeout(timer);
        if (pending) pending.abort();
        const enabled = $('#markdown').is(':checked');
        $('#md-tools').prop('hidden', !enabled);
        preview.prop('hidden', !enabled || !live);
        if (!enabled || !live) return;
        if (!field.value.trim()) return preview.text('输入正文后在这里预览');
        timer = setTimeout(function () {
            pending = $.post(preview.data('url'), {
                token: field.form.elements.token.value, description: field.value
            }, null, 'html').done(html => preview.html(html)).fail((xhr, status) => {
                if (status !== 'abort') preview.text('预览失败，请稍后重试。正文仍保留在输入框内。');
            });
        }, 350);
    }

    $('#md-tools [data-prefix]').on('click', function () {
        const start = field.selectionStart;
        const end = field.selectionEnd;
        const text = field.value.slice(start, end) || '文字';
        const prefix = this.dataset.prefix;
        const value = prefix + text + (this.dataset.suffix || '');
        if (field.value.length - (end - start) + value.length > field.maxLength) return;
        field.setRangeText(value, start, end);
        field.focus();
        field.setSelectionRange(start + prefix.length, start + prefix.length + text.length);
        refresh();
    });
    toggle.on('click', function () {
        live = !live;
        toggle.attr('aria-pressed', String(live)).text(live ? '关闭预览' : '实时预览');
        refresh();
    });
    $('#markdown').on('change', refresh);
    $(field).on('input', refresh);
    refresh();
});
