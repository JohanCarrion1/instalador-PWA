(function () {
  if (!/(^|\.)youtube\.com$/.test(location.hostname) || window.__tubeBlock) return;
  window.__tubeBlock = true;
  var RULES = window.__TUBE_RULES || { keys: [], hide: [], adShowing: [], skip: [] };
  var KEYS = RULES.keys;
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
  var CSS = RULES.hide.map(function (x) { return x + '{display:none!important}'; }).join('\n');
  var muted = false;
  function find(list) {
    for (var i = 0; i < list.length; i++) {
      try { var e = document.querySelector(list[i]); if (e) return e; } catch (err) {}
    }
    return null;
  }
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
    var ad = find(RULES.adShowing);
    if (ad && video) {
      if (!video.muted) { video.muted = true; muted = true; }
      if (isFinite(video.duration)) video.currentTime = video.duration;
      var skip = find(RULES.skip);
      if (skip) skip.click();
    } else if (muted && video) {
      video.muted = false;
      muted = false;
    }
  }, 300);
})();
