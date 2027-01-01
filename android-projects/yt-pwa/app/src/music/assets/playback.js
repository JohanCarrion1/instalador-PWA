(() => {
  if (window !== top || !window.TubePlayback || window.__tubeControl) return;
  let current, wanted = false, manual = false, transition = 0, previousId = '';
  let backgroundUntil = 0, recoveries = 0, pauseTap = -Infinity;
  let started = -Infinity, pendingEnd, retry, expires, gesture = -Infinity, generation = 0;
  const player = () => document.querySelector('#movie_player,ytmusic-player #player');
  const media = () => document.querySelector('#movie_player video,ytmusic-player video,video.html5-main-video')
    || document.querySelector('video,audio');
  const id = () => player()?.getVideoData?.()?.video_id || new URL(location.href).searchParams.get('v') || '';
  const notify = active => TubePlayback.postMessage((active ? '1:' : '0:') + document.title.slice(0,200));
  function cancel() {
    generation++;
    clearTimeout(pendingEnd);
    pendingEnd = null;
    clearTimeout(retry);
    clearTimeout(expires);
    transition = 0;
  }
  function pause(user) {
    cancel();
    wanted = false;
    manual = user;
    backgroundUntil = 0;
    notify(false);
  }
  function playing(m) {
    const changedTrack = transition && (current !== m || previousId !== id() || m.currentTime < 1);
    if (changedTrack) started = performance.now();
    cancel();
    current = m;
    previousId = id();
    wanted = true;
    manual = false;
    notify(true);
  }
  // Preserve playback across source replacements without treating every pause as an instruction to resume.
  function changing() {
    if (!wanted || manual) return;
    transition = Date.now() + 18000;
    clearTimeout(expires);
    expires = setTimeout(() => {
      const m = media();
      if (m && !m.paused && !m.ended) playing(m);
      else pause(false);
    }, 18000);
  }
  function resume(attempt = 0) {
    clearTimeout(retry);
    const m = media();
    if (!wanted || manual || Date.now() >= transition || !m || m.ended || m.error || !m.paused) return;
    if (m.readyState >= 2) {
      current = m;
      m.play().catch(() => {});
    }
    if (attempt < 4) retry = setTimeout(() => resume(attempt + 1), 650);
  }
  function step(next) {
    const direction = next ? 'next' : 'previous';
    const selectors = ['ytmusic-player-bar .' + direction + '-button',
      'ytmusic-player-bar #' + direction + '-button',
      'ytmusic-player-bar [aria-label*="' + (next ? 'Siguiente' : 'Anterior') + '" i]',
      'ytmusic-player-bar [aria-label*="' + (next ? 'Next' : 'Previous') + '" i]',
      next ? '.ytp-next-button' : '.ytp-prev-button'];
    const p = player(), method = next ? 'nextVideo' : 'previousVideo';
    const button = Array.from(document.querySelectorAll(selectors.join(','))).find(el =>
      !el.matches('[disabled],[aria-disabled="true"]') && el.getClientRects().length);
    const start = id(), m = media(), source = m?.currentSrc, time = m?.currentTime;
    const token = generation;
    if (!button && typeof p?.[method] !== 'function') return false;
    if (wanted) changing();
    if (!button) p[method]();
    else {
      button.click();
      // Retry only when neither the track nor the playback position changed to a new song.
      if (start && typeof p?.[method] === 'function') setTimeout(() => {
        if (token === generation && !manual && start === id() && m === media() &&
            source === m?.currentSrc && m?.currentTime >= time && !m.seeking && m.readyState >= 2 &&
            ![3, -1].includes(p.getPlayerState?.())) p[method]();
      }, 2200);
    }
    return true;
  }
  function end(m) {
    if (!wanted || manual || pendingEnd) return;
    changing();
    const start = id(), source = m.currentSrc;
    pendingEnd = setTimeout(() => {
      pendingEnd = null;
      if (!wanted || manual || media() !== m || !m.ended || start !== id() || source !== m.currentSrc) return;
      if (!step(true)) pause(false);
    }, 1600);
  }
  const user = () => performance.now() - gesture < 1000;
  for (const type of ['pointerdown','keydown','click']) document.addEventListener(type, e => {
    if (!e.isTrusted) return;
    gesture = performance.now();
    if (manual && e.type === 'click' && e.target.closest?.('#play-pause-button,.play-pause-button,ytmusic-player-queue-item,ytmusic-play-button')) manual = false;
    if (e.target.closest?.('#play-pause-button,.play-pause-button,.ytp-play-button') && !media()?.paused) {
      pauseTap = performance.now();
      started = -Infinity;
      cancel();
    }
    if (e.target.closest?.('.next-button,.previous-button,ytmusic-player-queue-item')) changing();
  }, true);
  for (const type of ['playing','pause','ended','emptied','loadstart','canplay','loadedmetadata','error']) {
    document.addEventListener(type, e => {
      const m = e.target;
      if (m !== media()) return;
      if (type === 'playing') {
        if (manual && !user()) { m.pause(); return; }
        playing(m);
      } else if (type === 'ended' || (type === 'pause' && m.ended)) end(m);
      else if (type === 'error') pause(false);
      else if (type === 'pause') {
        if (manual || !wanted || !m.paused) return;
        if (performance.now() - pauseTap < 1200) { pause(true); return; }
        if (Date.now() < backgroundUntil && recoveries > 0 && !m.error) {
          recoveries--;
          changing();
          clearTimeout(retry);
          retry = setTimeout(resume, 300);
          return;
        }
        if (user() && (!transition || e.target === document.activeElement)) { pause(true); return; }
        if (transition || (performance.now() - started < 1700 && !user()) || !m.readyState || (id() && previousId && id() !== previousId)) {
          changing();
          clearTimeout(retry);
          retry = setTimeout(resume, 500);
        } else {
          clearTimeout(retry);
          retry = setTimeout(() => {
            if (transition) resume();
            else if (media()?.paused && wanted) pause(false);
          }, 800);
        }
      } else if (type === 'emptied' || type === 'loadstart') changing();
      else if (transition) {
        clearTimeout(retry);
        retry = setTimeout(resume, 350);
      }
    }, true);
  }
  // Only recover pauses near an Android lifecycle change, never poll to force playback.
  window.__tubeBackground = hidden => {
    if (!hidden) { backgroundUntil = 0; return; }
    if (!wanted || manual) return;
    backgroundUntil = Date.now() + 9000;
    recoveries = 2;
    const m = media();
    if (m?.paused && !m.ended && !m.error && performance.now() - pauseTap > 1200) {
      changing();
      clearTimeout(retry);
      retry = setTimeout(resume, 300);
    }
  };
  window.addEventListener('visibilitychange', e => {
    if (document.hidden) window.__tubeBackground(true);
    if (wanted && !manual && document.hidden) e.stopImmediatePropagation();
  }, true);
  window.__tubeControl = command => {
    const m = media() || current;
    if (command === 'pause' || command === 'stop') {
      pause(true);
      m?.pause();
    } else if (command === 'play') {
      manual = false;
      pauseTap = -Infinity;
      m?.play().catch(() => {});
    } else if (command === 'next' || command === 'previous') {
      cancel();
      step(command === 'next');
    }
  };
  function ready() {
    const m = media();
    if (m && !m.paused && !m.ended) playing(m);
    new MutationObserver(() => {
      if (wanted && previousId && id() && previousId !== id()) changing();
      if (wanted) notify(true);
    }).observe(document.head, {childList:true, subtree:true, characterData:true});
  }
  if (document.readyState === 'loading') document.addEventListener('DOMContentLoaded', ready, {once:true});
  else ready();
})();