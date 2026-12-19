function () {
    let scrollArea = null;
    let touchY = null;
    let readingUntil = 0;
    let userActionUntil = 0;

    const inStudio = () => location.pathname === '/studio' || location.pathname.startsWith('/studio/');
    const reading = () => inStudio() && Date.now() < readingUntil && Date.now() >= userActionUntil;

    function conversationArea(target) {
        const root = document.getElementById('root');
        if (!inStudio() || !root || !(target instanceof Element) || !root.contains(target)) return null;
        if (target.closest('button, input, textarea, select, [contenteditable=true]')) return null;
        for (let element = target; element && root.contains(element); element = element.parentElement) {
            if (element.scrollHeight <= element.clientHeight + 1) continue;
            if (!/^(auto|scroll|overlay)$/.test(getComputedStyle(element).overflowY)) continue;
            if (element.closest('.markdown-prose') || element.querySelector('.markdown-prose')) return element;
        }
        return root.querySelector('.markdown-prose') ? document.scrollingElement : null;
    }

    document.addEventListener('touchstart', event => {
        if (event.touches.length !== 1) return;
        scrollArea = conversationArea(event.target);
        touchY = scrollArea ? event.touches[0].clientY : null;
    }, { capture: true, passive: true });
    document.addEventListener('touchmove', event => {
        if (touchY === null || event.touches.length !== 1) return;
        if (Math.abs(event.touches[0].clientY - touchY) >= 8) {
            readingUntil = Date.now() + 1200;
        }
    }, { capture: true, passive: true });
    function stopTouch() { touchY = null; }
    document.addEventListener('touchend', stopTouch, { capture: true, passive: true });
    document.addEventListener('touchcancel', stopTouch, { capture: true, passive: true });
    document.addEventListener('wheel', event => {
        scrollArea = conversationArea(event.target);
        if (scrollArea) readingUntil = Date.now() + 1200;
    }, { capture: true, passive: true });
    document.addEventListener('click', event => {
        if (event.isTrusted && event.target instanceof Element && event.target.closest('#root')) {
            userActionUntil = Date.now() + 500;
        }
    }, true);

    function guard(object, name, affectsConversation) {
        const original = object[name];
        if (typeof original !== 'function') return;
        object[name] = function (...args) {
            if (scrollArea && reading() && affectsConversation(this)) return;
            return original.apply(this, args);
        };
    }

    for (const name of ['scroll', 'scrollTo', 'scrollBy']) {
        guard(Element.prototype, name, element => element === scrollArea);
        guard(window, name, () => scrollArea === document.scrollingElement);
    }
    guard(Element.prototype, 'scrollIntoView', element => scrollArea.contains(element));

    const scrollTop = Object.getOwnPropertyDescriptor(Element.prototype, 'scrollTop');
    if (scrollTop?.set && scrollTop.configurable) {
        Object.defineProperty(Element.prototype, 'scrollTop', {
            ...scrollTop,
            set(value) {
                if (this !== scrollArea || !reading()) scrollTop.set.call(this, value);
            }
        });
    }
}
