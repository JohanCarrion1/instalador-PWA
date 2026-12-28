(function () {
  if (!/(^|\.)youtube\.com$/.test(location.hostname) || window.__tubeBlock) return;
  window.__tubeBlock = true;
  var KEYS = ['adPlacements', 'adSlots', 'playerAds', 'adBreakHeartbeatParams'];
  function prune(o) {
    if (!o || typeof o !== 'object') return o;
    [o, o.playerResponse].forEach(function (t) {
      if (t && typeof t === 'object') KEYS.forEach(function (k) { delete t[k]; });
    });
    return o;
  }
  var parse = JSON.parse;
  JSON.parse = function () { return prune(parse.apply(this, arguments)); };
  if (window.Response) {
    var json = Response.prototype.json;
    Response.prototype.json = function () { return json.apply(this, arguments).then(prune); };
  }
  var initial;
  Object.defineProperty(window, 'ytInitialPlayerResponse', {
    configurable: true,
    get: function () { return initial; },
    set: function (v) { initial = prune(v); }
  });
  var CSS = 'ytm-promoted-sparkles-web-renderer,ytm-promoted-video-renderer,ytm-companion-ad-renderer,' +
    'ytm-ad-slot-renderer,ad-slot-renderer,ytd-ad-slot-renderer,.ytp-ad-overlay-container,' +
    'ytm-rich-item-renderer:has(ytm-ad-slot-renderer){display:none!important}';
  var muted = false;
  setInterval(function () {
    var root = document.head || document.documentElement;
    if (root && !document.getElementById('tube-block-css')) {
      var s = document.createElement('style');
      s.id = 'tube-block-css';
      s.textContent = CSS;
      root.appendChild(s);
    }
    // Respaldo: si aun así aparece un anuncio, se silencia, se adelanta y se pulsa "Saltar".
    var video = document.querySelector('video');
    var ad = document.querySelector('.ad-showing');
    if (ad && video) {
      if (!video.muted) { video.muted = true; muted = true; }
      if (isFinite(video.duration)) video.currentTime = video.duration;
      var skip = document.querySelector('.ytp-ad-skip-button,.ytp-ad-skip-button-modern,.ytp-skip-ad-button');
      if (skip) skip.click();
    } else if (muted && video) {
      video.muted = false;
      muted = false;
    }
  }, 300);
})();
