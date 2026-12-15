jQuery(function ($) {
    const form = $('#comment-form');
    if (!form.length) return;

    const body = form.find('textarea');
    const submit = form.find(':submit');
    const cancel = form.find('.comment-cancel');
    const error = $('#comment-error');
    const endpoint = form[0].action;
    let sending = false;

    function setReply(id, name) {
        form.find('[name=replyTo]').val(id);
        form.find('label').text(id ? '回复 @' + name : '写评论');
        submit.text(id ? '发送回复' : '发表评论');
        cancel.toggleClass('hidden', !id);
        error.empty();
    }

    // 监听固定的父节点，局部更新后新增的评论也能直接回复。
    $('#comments').on('click', '.comment-reply', function (event) {
        event.preventDefault();
        if (sending) return;
        const name = $(this).closest('.comment-item').find('.feed-author strong').text();
        setReply(this.dataset.id, name);
        body.trigger('focus');
    });

    function updateLocation(page, hash) {
        const url = new URL(location.href);
        url.searchParams.delete('replyTo');
        url.searchParams.set('commentPage', page);
        url.hash = hash;
        history.replaceState(null, '', url);
    }

    cancel.on('click', function (event) {
        event.preventDefault();
        if (sending) return;
        body.val('');
        setReply('', '');
        updateLocation($('#comment-list').attr('data-page'), 'comment-form');
        body.trigger('focus');
    });

    function busy(value) {
        sending = value;
        submit.prop('disabled', value);
        body.prop('readOnly', value);
        cancel.toggleClass('disabled', value);
        if (value) submit.text('发送中…');
        else submit.text(form.find('[name=replyTo]').val() ? '发送回复' : '发表评论');
    }

    // 片段请求返回 HTML 错误页，两种响应共用业务编号。
    function showError(xhr) {
        const doc = new DOMParser().parseFromString(xhr.responseText || '', 'text/html');
        const info = doc.querySelector('#error-message');
        const code = Number(xhr.responseJSON?.code ?? info?.dataset.code);
        const message = xhr.responseJSON?.message || info?.textContent
            || '无法确认发送结果，可直接重试同一条评论。';

        if (code === 3001) {
            // 目标失效时保留草稿，不自动改发顶层评论。
            setReply('', '');
            updateLocation($('#comment-list').attr('data-page'), 'comment-form');
            error.text(message + ' 已保留草稿，请重新选择回复目标。');
            return;
        }
        error.text(message);
        if (code === 1001 || code === 1005) {
            $('<a>', {href: error.attr('data-login'), target: '_blank', rel: 'noopener',
                text: '重新登录'}).appendTo(error);
        } else if (code === 2001) {
            error.append(' 请复制草稿后返回首页。');
        } else if (code === 3002) {
            body.trigger('focus');
        }
    }

    form.on('submit', function (event) {
        event.preventDefault();
        if (sending) return;
        if (!body.val().trim()) {
            error.text('请输入评论内容。');
            return;
        }
        error.empty();
        busy(true);
        $.ajax({
            url: endpoint + '?ajax=fragment',
            method: 'POST',
            data: form.serialize(),
            dataType: 'html',
            timeout: 15000
        }).fail(showError).done(function (html) {
            const list = $(html).filter('#comment-list');
            const id = list.attr('data-focus');
            const added = list.find('#comment-' + id);
            if (!added.length || !list.attr('data-next')) {
                error.text('无法确认发送结果，请刷新核对后再试。');
                return;
            }
            form.find('[name=submissionId]').val(list.attr('data-next'));
            body.val('');
            setReply('', '');
            $('#comment-list').replaceWith(list);
            $('.post-comment-count').text(list.attr('data-count') + ' 评论');
            const page = list.attr('data-page');
            form.find('[name=commentPage]').val(page);
            updateLocation(page, added[0].id);
            added[0].scrollIntoView({block: 'center'});
        }).always(function () {
            busy(false);
        });
    });
});
