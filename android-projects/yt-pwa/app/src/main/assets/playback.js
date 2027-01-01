(() => {
  if (window !== top || !window.TubePlayback || window.__tubeControl) return;
  let current;
  function report() {
    const live = Array.from(document.querySelectorAll('video,audio')).find(m => !m.paused && !m.ended);
    if (live) current = live;
    TubePlayback.postMessage((live ? '1:' : '0:') + document.title.slice(0,200));
  }
  for (const event of ['playing','pause','ended','emptied']) document.addEventListener(event, report, true);
  document.addEventListener('DOMContentLoaded', () => {
    new MutationObserver(report).observe(document.head, {childList:true, subtree:true, characterData:true});
    report();
  }, {once:true});
  window.__tubeControl = command => {
    if (command === 'play') current?.play().catch(() => {});
    if (command === 'pause' || command === 'stop') current?.pause();
    if (command === 'next') document.querySelector('ytmusic-player-bar .next-button,.ytp-next-button,.player-controls-middle button[aria-label*="Siguiente"]')?.click();
    if (command === 'previous') document.querySelector('ytmusic-player-bar .previous-button,.ytp-prev-button,.player-controls-middle button[aria-label*="Anterior"]')?.click();
  };
  report();
})();