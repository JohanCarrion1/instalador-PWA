(() => {
    const adjustViewport = () => {
        const viewport = document.querySelector('meta[name="viewport"]');
        if (!viewport) return false;
        const otherDirectives = viewport.content.split(',').map(directive => directive.trim())
            .filter(directive => directive && !/^(width|initial-scale|minimum-scale|maximum-scale|user-scalable)\s*=/i.test(directive));
        const content = ['width=980', ...otherDirectives].join(',');
        if (viewport.content !== content) viewport.content = content;
        return true;
    };
    if (adjustViewport() || document.readyState !== 'loading') return;
    const observer = new MutationObserver(() => {
        if (adjustViewport()) observer.disconnect();
    });
    observer.observe(document, { childList: true, subtree: true });
    document.addEventListener('DOMContentLoaded', () => observer.disconnect(), { once: true });
})();
