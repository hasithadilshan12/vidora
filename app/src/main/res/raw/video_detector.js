(function () {
  if (window.__vidoraHook) {
    window.__vidoraScan && window.__vidoraScan();
    return;
  }
  window.__vidoraHook = true;
  window.__vidoraLast = null;

  var STRONG_AD = ['advert', 'advertisement', 'advertising', 'sponsor', 'sponsored',
    'promo', 'banner', 'dfp', 'gpt', 'prebid', 'outbrain', 'taboola',
    'trafficjunky', 'exoclick', 'doubleclick', 'adslot', 'adunit', 'adbox', 'adcontainer'];

  function bad(u) {
    u = (u || '').toLowerCase();
    return !u || u.indexOf('blob:') === 0 || u.indexOf('data:') === 0
      || u.indexOf('about:') === 0;
  }

  function isAdName(el) {
    var cls = typeof el.className === 'string' ? el.className : '';
    var parts = ((el.id || '') + ' ' + cls).toLowerCase().split(' ');
    for (var i = 0; i < parts.length; i++) {
      var p = parts[i];
      if (!p) continue;
      if (p.indexOf('player') >= 0 || p.indexOf('videojs') >= 0) continue;
      for (var k = 0; k < STRONG_AD.length; k++) {
        if (p.indexOf(STRONG_AD[k]) >= 0) return true;
      }
      if (p === 'ad' || p === 'ads') return true;
      if (p.indexOf('ad-') === 0 || p.indexOf('ad_') === 0) return true;
      if (p.slice(-3) === '-ad' || p.slice(-3) === '_ad') return true;
      if (p.indexOf('-ad-') >= 0 || p.indexOf('_ad_') >= 0) return true;
      if (p.indexOf('-ads-') >= 0 || p.indexOf('_ads_') >= 0) return true;
    }
    return false;
  }

  function inAdSlot(v) {
    var n = v;
    for (var i = 0; n && n !== document.body && i < 10; i++, n = n.parentElement) {
      if (isAdName(n)) return true;
    }
    return false;
  }

  var PLAYER_WORDS = ['player', 'watch', 'video', 'media', 'movie', 'stream', 'plyr', 'jwplayer'];

  function inPlayer(v) {
    var n = v;
    for (var i = 0; n && n !== document.body && i < 8; i++, n = n.parentElement) {
      var cls = typeof n.className === 'string' ? n.className : '';
      var name = ((n.id || '') + ' ' + cls).toLowerCase();
      for (var k = 0; k < PLAYER_WORDS.length; k++) {
        if (name.indexOf(PLAYER_WORDS[k]) >= 0) return true;
      }
    }
    return false;
  }

  function send(u, t, p, w, h, s) {
    try {
      VidoraBridge.onVideo(JSON.stringify({
        url: u,
        title: t || document.title,
        poster: p || '',
        w: w || 0,
        h: h || 0,
        score: s || 0,
        page: location.href
      }));
    } catch (e) {
    }
  }

  function scan() {
    try {
      var vw = window.innerWidth || 1, vh = window.innerHeight || 1;
      var best = null, bestScore = 0;
      var vs = document.querySelectorAll('video');

      for (var i = 0; i < vs.length; i++) {
        var v = vs[i];
        var s = v.currentSrc || v.getAttribute('src');
        if (!s) {
          var so = v.querySelector('source');
          if (so) s = so.getAttribute('src') || so.src;
        }
        if (bad(s)) continue;

        var r = v.getBoundingClientRect();
        var iw = v.videoWidth || 0, ih = v.videoHeight || 0;
        var playing = !v.paused && !v.ended && v.readyState > 2;
        var muted = !!v.muted;

        var visW = Math.max(0, Math.min(r.right, vw) - Math.max(r.left, 0));
        var visH = Math.max(0, Math.min(r.bottom, vh) - Math.max(r.top, 0));
        var visArea = visW * visH;
        var visible = visArea > 0;

        if (!visible && !playing) continue;
        if (visArea < 60000 && !playing) continue;
        if (playing && muted) continue;
        if (inAdSlot(v)) continue;
        if (r.height > 0 && r.height < 140 && r.width > 240) continue;

        var cs = window.getComputedStyle(v);
        if ((cs.position === 'fixed' || cs.position === 'sticky') && r.height < 200) continue;
        if (iw > 0 && ih > 0 && iw / ih > 3.4 && visArea < 200000) continue;

        var score = 0;
        if (v === window.__vidoraLast) score += 5000;
        if (playing) score += 2200;
        if (!muted) score += 250;
        if (v.currentTime > 0) score += 150;
        if (v.controls) score += 300;
        if (inPlayer(v)) score += 300;
        score += Math.min(visArea / 1200, 700);
        if (visible) score += 150;

        var cx = r.left + r.width / 2, cy = r.top + r.height / 2;
        var dx = Math.abs(cx - vw / 2) / (vw / 2);
        var dy = Math.abs(cy - vh / 2) / (vh / 2);
        score += Math.max(0, 180 - (dx + dy) * 90);

        if (score > bestScore) {
          bestScore = score;
          best = {
            url: s,
            w: iw || Math.round(r.width),
            h: ih || Math.round(r.height),
            score: score,
            poster: v.poster || ''
          };
        }
      }

      if (best) send(best.url, document.title, best.poster, best.w, best.h, best.score);

      var ms = document.querySelectorAll('meta[property="og:video"],'
        + 'meta[property="og:video:url"],meta[property="og:video:secure_url"],'
        + 'meta[name="twitter:player:stream"]');
      for (var k = 0; k < ms.length; k++) {
        var mu = ms[k].content || '';
        if (!bad(mu)) send(mu, document.title, '', 0, 0, 550);
      }
    } catch (e) {
    }
  }

  window.__vidoraScan = scan;
  document.addEventListener('play', function (e) {
    var v = e.target;
    if (v && v.tagName === 'VIDEO') {
      window.__vidoraLast = v;
      setTimeout(scan, 400);
      setTimeout(scan, 2500);
    }
  }, true);

  scan();
  var n = 0;
  var t = setInterval(function () {
    scan();
    if (++n > 30) clearInterval(t);
  }, 3000);
})();
