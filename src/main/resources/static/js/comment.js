jQuery(function ($) {
    const area = $('#comments');
    const status = $('#discussion-status');
    const endpoint = area.attr('data-endpoint');
    let writing = false;
    let pendingReply = null;

    function setReply(id, name) {
        $('#comment-form [name=replyTo]').val(id);
        $('#comment-form label').text(id ? '回复 @' + name : '写评论');
        $('#comment-form :submit').text(id ? '发送回复' : '发表评论');
        $('.comment-cancel').toggleClass('hidden', !id);
        $('#comment-error').empty();
    }

    function locationFor(id, hash) {
        const url = new URL(location.href);
        url.searchParams.delete('replyTo');
        url.searchParams.delete('focus');
        if (id) url.searchParams.set('focus', id);
        url.searchParams.set('commentPage', $('#comment-list').attr('data-page'));
        url.hash = hash;
        history.replaceState(null, '', url);
    }

    function updateTimes() {
        area.find('time[data-time]').each(function () {
            const minutes = Math.max(0, Math.floor((Date.now() - Number(this.dataset.time)) / 60000));
            this.textContent = minutes < 1 ? '刚刚' : minutes < 60 ? minutes + ' 分钟前'
                : minutes < 1440 ? Math.floor(minutes / 60) + ' 小时前'
                : minutes < 10080 ? Math.floor(minutes / 1440) + ' 天前' : this.title;
        });
    }

    function showError(xhr, submitting) {
        const doc = new DOMParser().parseFromString(xhr.responseText || '', 'text/html');
        const info = doc.querySelector('#error-message');
        const code = Number(xhr.responseJSON?.code ?? info?.dataset.code);
        const message = xhr.responseJSON?.message || info?.textContent || '请求失败，请检查网络后重试。';
        status.text(message);
        if (code === 1001 || code === 1005) {
            $('<a>', {href: status.attr('data-login'), class: 'community-login', text: '重新登录'}).appendTo(status);
        } else if (code === 1003) {
            $('<button>', {type: 'button', class: 'refresh-session', text: '更新登录状态'}).appendTo(status);
        } else if (code === 3001 && submitting === true) {
            setReply('', '');
            locationFor(null, 'comment-form');
            status.append(' 已保留草稿，请重新选择回复目标。');
        } else if (code === 2001) {
            status.append(' 请复制草稿后返回首页。');
        }
        status[0].scrollIntoView({block: 'nearest'});
    }

    function showList(html, submitted) {
        const list = $(html).filter('#comment-list');
        const id = list.attr('data-focus');
        if (!list.length || (submitted && (!list.attr('data-next') || !list.find('#comment-' + id).length))) {
            status.text('无法确认操作结果，请刷新核对。');
            return false;
        }
        $('#comment-list').replaceWith(list);
        const count = list.attr('data-count');
        $('.post-comment-count').text(count + ' 评论');
        $('.discussion-total').text(count);
        $('#comment-form [name=commentPage]').val(list.attr('data-page'));
        if (submitted) {
            $('#comment-form [name=submissionId]').val(list.attr('data-next'));
            $('#comment-body').val('');
            setReply('', '');
            locationFor(id, 'comment-' + id);
            document.getElementById('comment-' + id).scrollIntoView({block: 'center'});
        }
        updateTimes();
        return true;
    }

    function toggle(thread, open) {
        thread.find('.reply-panel').prop('hidden', !open);
        thread.find('.thread-toggle').attr('aria-expanded', String(open))
            .find('.toggle-text').text(open ? '收起' : '展开');
    }

    function loadReplies(thread, page) {
        const button = thread.find('.thread-toggle');
        const panel = thread.find('.reply-panel');
        if (!button.length || button.prop('disabled')) return;
        button.prop('disabled', true);
        panel.attr('aria-busy', 'true');
        status.empty();
        $.ajax({url: button.attr('data-url'), data: {page}, dataType: 'html', timeout: 15000})
            .done(function (html) {
                if (!thread[0].isConnected) return;
                const replies = $(html).filter('.comment-replies');
                if (!replies.length) return status.text('加载失败，请重试。');
                panel.empty().append(replies);
                button.find('.reply-total').text(replies.attr('data-total') + ' 条回复');
                toggle(thread, true);
                updateTimes();
                if (page > 1 || panel[0].getBoundingClientRect().top < 0) {
                    button[0].scrollIntoView({block: 'start'});
                }
            }).fail(showError).always(function () {
                button.prop('disabled', false);
                panel.removeAttr('aria-busy');
            });
    }

    // 收起仅隐藏 DOM，重新展开同一页不需要网络请求。
    area.on('click', '.thread-toggle', function () {
        const thread = $(this).closest('.comment-thread');
        if (thread.find('.comment-replies').length) {
            toggle(thread, this.getAttribute('aria-expanded') !== 'true');
        } else {
            loadReplies(thread, 1);
        }
    }).on('click', '.reply-pages button', function () {
        loadReplies($(this).closest('.comment-thread'), Number(this.dataset.page));
    });

    area.on('click', '.comment-reply', function (event) {
        event.preventDefault();
        if (writing) return;
        const name = $(this).closest('.comment-item').find('.feed-author strong').text();
        if (!$('#comment-form').length) {
            pendingReply = {id: this.dataset.id, name};
            openLogin();
            return;
        }
        status.empty();
        setReply(this.dataset.id, name);
        $('#comment-body').trigger('focus');
    }).on('click', '.comment-cancel', function (event) {
        event.preventDefault();
        if (writing) return;
        $('#comment-body').val('');
        setReply('', '');
        status.empty();
        locationFor(null, 'comment-form');
        $('#comment-body').trigger('focus');
    });

    function busy(value) {
        writing = value;
        $('#comment-form :submit').prop('disabled', value);
        $('#comment-body').prop('readOnly', value);
        $('.comment-cancel').toggleClass('disabled', value);
        area.attr('aria-busy', String(value));
    }

    area.on('submit', '#comment-form', function (event) {
        event.preventDefault();
        if (writing) return;
        if (!$('#comment-body').val().trim()) {
            $('#comment-error').text('请输入评论内容。');
            return;
        }
        status.empty();
        $('#comment-error').empty();
        busy(true);
        $('#comment-form :submit').text('发送中…');
        $.ajax({
            url: endpoint + '?ajax=fragment', method: 'POST',
            data: $(this).serialize(), dataType: 'html', timeout: 15000
        }).done(html => showList(html, true)).fail(function (xhr) {
            showError(xhr, true);
        }).always(function () {
            busy(false);
            $('#comment-form :submit').text($('#comment-form [name=replyTo]').val() ? '发送回复' : '发表评论');
        });
    });

    area.on('click', '.comment-like, .comment-delete', function () {
        if (writing) return;
        if (!$('#comment-form').length) return openLogin();
        const button = $(this);
        const id = button.closest('.comment-item').attr('data-id');
        const deleting = button.hasClass('comment-delete');
        const liked = button.attr('aria-pressed') !== 'true';
        if (deleting && !confirm('删除这条评论？其他人的回复会保留。')) return;
        const root = button.closest('.comment-thread').attr('data-root');
        const panel = button.closest('.comment-thread').find('.reply-panel:not([hidden]) .comment-replies');
        const page = panel.attr('data-page');
        busy(true);
        status.empty();
        button.prop('disabled', true);
        $.ajax({
            url: endpoint + '/' + id + (deleting ? '/delete' : '/like'),
            method: 'POST', timeout: 15000, dataType: deleting ? 'html' : 'json',
            data: {token: $('#comment-form [name=token]').val(), liked,
                commentPage: $('#comment-list').attr('data-page')}
        }).done(function (data) {
            if (!deleting) {
                button.attr('aria-pressed', String(liked)).attr('aria-label', liked ? '取消点赞' : '点赞')
                    .find('.like-count').text(data.data);
                return;
            }
            if (!showList(data, false)) return;
            if ($('#comment-form [name=replyTo]').val() === id) setReply('', '');
            locationFor(null, 'comments');
            if (page) loadReplies($('#comment-list [data-root="' + root + '"]'), Number(page));
        }).fail(showError).always(function () {
            button.prop('disabled', false);
            busy(false);
        });
    });

    // 只在用户主动点击时打开授权窗口，不传递令牌或授权码。
    function openLogin() {
        const url = status.attr('data-login') + '?popup=true';
        window.open(url, '_blank', 'noopener,popup,width=640,height=760');
        status.text('登录后将自动更新。如果窗口未打开，');
        $('<a>', {href: url, target: '_blank', rel: 'noopener', text: '点击这里登录'}).appendTo(status);
        status[0].scrollIntoView({block: 'nearest'});
    }

    $(document).on('click', '.community-login', function (event) {
        event.preventDefault();
        pendingReply = null;
        openLogin();
    });

    let refreshing = false;
    function refreshSession() {
        if (refreshing) return;
        if (writing) {
            status.text('登录状态已变化。');
            $('<button>', {type: 'button', class: 'refresh-session', text: '更新登录状态'}).appendTo(status);
            return;
        }
        refreshing = true;
        const url = new URL(location.href);
        url.search = '';
        url.hash = '';
        url.searchParams.set('refreshSession', 'true');
        url.searchParams.set('commentPage', $('#comment-list').attr('data-page'));
        $.ajax({url: url.href, cache: false, dataType: 'html', timeout: 15000})
            .done(function (html) {
                const doc = new DOMParser().parseFromString(html, 'text/html');
                if (!doc.querySelector('#comment-form')) {
                    status.text('登录状态已失效。');
                    $('<a>', {href: status.attr('data-login'), class: 'community-login', text: '重新登录'}).appendTo(status);
                    return;
                }
                if (writing) return;
                const draft = $('#comment-body').val() || '';
                const key = $('#comment-form [name=submissionId]').val();
                const target = pendingReply || {
                    id: $('#comment-form [name=replyTo]').val(),
                    name: $('#comment-form label').text().replace(/^回复 @/, '')
                };
                pendingReply = null;
                $('nav.navbar').replaceWith(doc.querySelector('nav.navbar'));
                const team = doc.querySelector('#team');
                if (team) $('#team').replaceWith(team);
                $('.question-feed > article').replaceWith(doc.querySelector('.question-feed > article'));
                area.find('#comment-form, .community-login, #comment-list').remove();
                area.find('hr').before(doc.querySelector('#comment-form'));
                area.append(doc.querySelector('#comment-list'));
                $('.discussion-total').text($('#comment-list').attr('data-count'));
                $('#comment-body').val(draft);
                if (key) $('#comment-form [name=submissionId]').val(key);
                if (target.id) setReply(target.id, target.name);
                status.text('登录状态已更新，请确认内容后发送。');
                updateTimes();
                if (target.id || draft) $('#comment-body').trigger('focus');
            }).fail(showError).always(function () { refreshing = false; });
    }
    area.on('click', '.refresh-session', refreshSession);
    if ('BroadcastChannel' in window) {
        const channel = new BroadcastChannel('community-auth');
        channel.onmessage = event => { if (event.data === 'signed-in') refreshSession(); };
    } else {
        window.addEventListener('storage', event => {
            if (event.key === 'community-signed-in') refreshSession();
        });
    }
    updateTimes();
    setInterval(updateTimes, 60000);
});
