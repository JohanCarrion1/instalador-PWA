function (percent, host) {
    if (location.hostname.toLowerCase().replace(/\.$/, '') !== host) return;
    const root = document.documentElement;
    if (!root) return;
    const property = Symbol.for('com.johancarrion.arion.pageZoom');
    const original = root[property];

    if (percent === 100) {
        if (!original) return;
        if (original.value) root.style.setProperty('zoom', original.value, original.priority);
        else root.style.removeProperty('zoom');
        delete root[property];
        return;
    }

    if (!original) {
        root[property] = {
            value: root.style.getPropertyValue('zoom'),
            priority: root.style.getPropertyPriority('zoom')
        };
    }
    root.style.setProperty('zoom', String(percent / 100), 'important');
}
