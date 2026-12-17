$(function () {
    const field = document.getElementById('description');
    const preview = $('#md-preview');
    const toggle = $('#md-toggle');
    let live = false;
    let timer, pending;

    const picker = document.getElementById('md-picker');
    const status = $('#upload-status');
    let uploading = false;

    async function insertImages(files) {
        if (!files.length || uploading || !$('#markdown').is(':checked')) return;
        const existing = (field.value.match(/!\[[^\]]*\]\(\/media\//g) || []).length;
        if (existing + files.length > 9) return status.text('正文最多插入 9 张图片。');
        if (files.some(file => !['image/jpeg','image/png'].includes(file.type) || file.size > 5*1024*1024))
            return status.text('仅支持不超过 5 MB 的 JPG 或 PNG。');
        const start = field.selectionStart;
        const end = field.selectionEnd;
        if (field.value.length - (end-start) + files.length*56 > field.maxLength)
            return status.text('正文剩余长度不足，请缩短后重试。');
        uploading = true;
        field.readOnly = true;
        const controls = $(field.form).find(':submit, #md-tools button, #markdown').filter(':enabled').prop('disabled',true);
        let inserted = '';
        try {
            for (const file of files) {
                status.text('正在上传图片…');
                const data = new FormData();
                data.append('file',file);
                data.append('token',field.form.elements.token.value);
                const response = await fetch($('#md-image').data('url'), {
                    method:'POST', body:data, headers:{Accept:'application/json'}, signal:AbortSignal.timeout(60000)
                });
                if (!response.ok) throw new Error();
                const {url} = await response.json();
                inserted += '\n![图片](' + url + ')\n';
            }
            status.text('图片已插入，可修改方括号中的图片说明。');
        } catch {
            status.text('部分图片上传失败，请检查图片和登录状态。');
        } finally {
            if (inserted) field.setRangeText(inserted,start,end,'end');
            field.readOnly = uploading = false;
            controls.prop('disabled',false);
            field.focus();
            refresh();
        }
    }

    $('#md-image').on('click', () => picker.click());
    picker.onchange = () => { insertImages([...picker.files]); picker.value = ''; };
    for (const event of ['paste','drop','dragover']) field.addEventListener(event, e => {
        const data = e.clipboardData || e.dataTransfer;
        if (!data || !data.types.includes('Files')) return;
        e.preventDefault();
        if (event !== 'dragover') insertImages([...data.files]);
    });

    function refresh() {
        clearTimeout(timer);
        if (pending) pending.abort();
        const enabled = $('#markdown').is(':checked');
        status.prop('hidden', !enabled);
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
