(() => {
  if (window !== top || window.__chatLayout) return;
  const dola = location.hostname === 'www.dola.com' || location.hostname === 'dola.com';
  if (!dola && location.hostname !== 'chatgpt.com') return;
  window.__chatLayout = true;

  // Keep the WebView at its real size. Let Chromium lay out fixed and sticky controls.
  function viewport() {
    if (!document.head) return;
    let meta = Array.from(document.querySelectorAll('meta[name="viewport"]')).pop();
    if (!meta) {
      meta = document.createElement('meta');
      meta.name = 'viewport';
      document.head.append(meta);
    }
    const value = 'width=device-width, initial-scale=0.8, minimum-scale=0.8, interactive-widget=resizes-content';
    if (meta.content !== value) meta.content = value;
  }
  function start() {
    viewport();
    new MutationObserver(viewport).observe(document.head, {
      childList: true, subtree: true, attributes: true, attributeFilter: ['content']
    });
    const style = document.createElement('style');
    style.textContent = 'html,body{overscroll-behavior-y:none!important}';
    document.head.append(style);
    if (!dola) return;

    style.textContent += `
      [data-jc-header]{box-sizing:border-box!important;padding-left:54px!important;min-width:0!important;overflow-x:auto!important;scrollbar-width:none}
      [data-jc-panel]{display:none!important}
      [data-jc-chat]{flex:1 1 100%!important;width:100%!important;max-width:none!important;
        min-width:0!important;margin-inline-start:0!important;left:0!important;grid-column:1/-1!important}
    `;
    const toggle = document.createElement('button');
    toggle.type = 'button';
    toggle.style.cssText = 'position:fixed;top:2px;z-index:2147483646;width:40px;height:40px;padding:0;' +
      'border:0;border-radius:10px;color:#fff;background:#242424;touch-action:manipulation';
    const icon = document.createElement('span');
    icon.style.cssText = 'display:block;margin:auto;width:15px;height:14px;border:1.5px solid currentColor;border-radius:5px';
    const line = document.createElement('span');
    line.style.cssText = 'display:block;margin-left:5px;height:100%;border-left:1.5px solid currentColor';
    icon.append(line);
    toggle.append(icon);
    function nativePanelButton(edge) {
      return Array.from(document.querySelectorAll('button,[role="button"],[aria-label],[title],[data-testid]')).some(el => {
        if (el === toggle) return false;
        const label = ['aria-label','title','data-testid'].map(k => el.getAttribute(k) || '').join(' ');
        if (!/side[-_ ]?bar|barra lateral|panel lateral|toggle[-_ ]?panel|plegar menú|侧边栏/i.test(label)) return false;
        const r = el.getBoundingClientRect();
        return r.width > 0 && r.width < 100 && r.height > 0 && r.top >= 0 && r.top < 64 &&
          r.left < edge + 100 && getComputedStyle(el).visibility !== 'hidden' && getComputedStyle(el).opacity !== '0';
      });
    }
    document.body.append(toggle);
    let panel, chat, expanded = false;
    function findColumns() {
      // Find the two full-height columns by geometry, independent of generated class names.
      const w = document.documentElement.clientWidth, h = document.documentElement.clientHeight;
      for (const y of [0.45, 0.7, 0.15]) {
        let node = document.elementFromPoint(12, h * y);
        for (; node && node !== document.body; node = node.parentElement) {
          const r = node.getBoundingClientRect();
          if (Math.abs(r.left) > 5 || r.width < 100 || r.width > w * .76 || r.height < h * .68) continue;
          for (const sibling of node.parentElement.children) {
            const other = sibling.getBoundingClientRect();
            if (sibling !== node && other.height > h * .65 && other.right >= w - 24 &&
                Math.abs(other.left - r.right) < 36 && other.width > w * .2) {
              panel = node;
              chat = sibling;
              return true;
            }
          }
        }
      }
      return false;
    }
    let header;
    function reserveHeader(edge) {
      if (toggle.hidden || !header?.isConnected || !chat.contains(header)) {
        header?.removeAttribute('data-jc-header');
        header = null;
      }
      if (toggle.hidden || header) return;
      for (const el of document.elementsFromPoint(edge + 65, 21)) {
        if (!chat.contains(el) || el === chat) continue;
        const r = el.getBoundingClientRect();
        if (r.top >= -4 && r.height >= 32 && r.height <= 86 &&
            Math.abs(r.left - edge) < 12 && r.width >= chat.clientWidth * .8) {
          header = el;
          header.setAttribute('data-jc-header', '');
          break;
        }
      }
    }
    function render() {
      if (!panel?.isConnected || !chat?.isConnected) {
        panel?.removeAttribute('data-jc-panel');
        chat?.removeAttribute('data-jc-chat');
        panel = chat = null;
        if (!findColumns()) { toggle.hidden = true; return; }
      }
      panel.toggleAttribute('data-jc-panel', expanded);
      chat.toggleAttribute('data-jc-chat', expanded);
      const edge = panel.getBoundingClientRect().right;
      toggle.hidden = !expanded && (edge < 90 || nativePanelButton(edge));
      reserveHeader(edge);
      toggle.style.left = (edge + 9) + 'px';
      toggle.title = expanded ? 'Mostrar chats' : 'Maximizar chat';
      toggle.setAttribute('aria-label', toggle.title);
    }
    toggle.onclick = () => {
      expanded = !expanded;
      render();
      window.dispatchEvent(new Event('resize'));
    };
    let pending = false;
    function schedule() {
      if (pending) return;
      pending = true;
      requestAnimationFrame(() => { pending = false; render(); });
    }
    new MutationObserver(() => {
      schedule();
    }).observe(document.body, {childList:true, subtree:true});
    window.addEventListener('resize', schedule);
    window.addEventListener('load', schedule);
    render();
  }
  if (document.readyState === 'loading') {
    const early = new MutationObserver(() => {
      if (document.querySelector('meta[name="viewport"]')) { early.disconnect(); viewport(); }
    });
    early.observe(document, {childList:true, subtree:true});
    document.addEventListener('DOMContentLoaded', () => early.disconnect(), {once:true});
    document.addEventListener('DOMContentLoaded', start, {once:true});
  } else start();
})();