$(function () {
    const input = $('#tag');
    const buttons = $('.tag-panel button');
    const categories = $('.tag-categories button');
    categories.on('click', function () {
        categories.attr('aria-pressed', 'false');
        $(this).attr('aria-pressed', 'true');
        $('.tag-panel').prop('hidden', true);
        document.getElementById(this.getAttribute('aria-controls')).hidden = false;
    });
    const selected = () => new Set(input.val().split(/[,，]/).map(s => s.trim()).filter(Boolean));
    function sync() {
        const names = selected();
        buttons.each(function () {
            const active = names.has(this.textContent);
            $(this).toggleClass('btn-primary', active).attr('aria-pressed', String(active));
        });
        $('#tag-options small').text(names.size + ' / 5');
    }
    buttons.on('click', function () {
        const names = selected();
        if (!names.delete(this.textContent)) {
            if (names.size >= 5) return $('#tag-options small').text('最多选择 5 个标签，请先取消一个');
            names.add(this.textContent);
        }
        input.val([...names].join(','));
        sync();
    });
    input.on('input', sync);
    sync();
});
