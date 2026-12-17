$(function () {
    function refresh() {
        const badge = $('#unread');
        if (document.hidden || !badge.length) return;
        $.getJSON(badge.data('url')).done(count => {
            badge.text(count > 0 ? count : '');
            $('#profile-unread').text(count).attr('aria-label', count + ' 条未读消息');
            $('#read-all').prop('disabled', count === 0);
        });
    }
    refresh();
    setInterval(refresh, 30000);
    document.addEventListener('visibilitychange', refresh);
    window.addEventListener('pageshow', event => { if (!event.persisted) return;
        if ($('.profile-content.inbox').length) location.reload();
        else refresh(); });
});
