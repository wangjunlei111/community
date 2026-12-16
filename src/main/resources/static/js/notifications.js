$(function () {
    function refresh() {
        const badge = $('#unread');
        if (document.hidden || !badge.length) return;
        $.getJSON(badge.data('url')).done(count => badge.text(count > 0 ? count : ''));
    }
    refresh();
    setInterval(refresh, 30000);
    document.addEventListener('visibilitychange', refresh);
    window.addEventListener('pageshow', event => { if (event.persisted) refresh(); });
});
