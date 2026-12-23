package com.adshield.app.browser

/** JavaScript added to every page opened in Ad-free Web. */
internal object PageScripts {

    /**
     * Hides common advert boxes. On YouTube it also mutes a playing advert, presses Skip, and
     * jumps to the end of short adverts. YouTube changes its pages often, so this is best-effort.
     */
    const val SHIELD = """
(function () {
  if (window.__neraShield) { return; }
  window.__neraShield = true;

  var rules = [
    'ins.adsbygoogle', '[id^="google_ads_"]', '[id^="div-gpt-ad"]',
    'ytm-promoted-sparkles-web-renderer', 'ytm-promoted-video-renderer',
    'ytm-companion-ad-renderer', 'ytm-ad-slot-renderer', 'ytd-ad-slot-renderer',
    'ytd-in-feed-ad-layout-renderer', 'ytd-promoted-sparkles-web-renderer',
    'ytd-display-ad-renderer', 'ytd-banner-promo-renderer',
    '#player-ads', '#masthead-ad', '.ytp-ad-overlay-container'
  ].join(',') + '{display:none !important}';

  function addStyle() {
    var root = document.head || document.documentElement;
    if (!root || document.getElementById('nera-shield-style')) { return; }
    var style = document.createElement('style');
    style.id = 'nera-shield-style';
    style.textContent = rules;
    root.appendChild(style);
  }

  var inAd = false;
  var wasMuted = false;

  function watchVideo() {
    var host = location.hostname;
    if (host !== 'youtube.com' && !host.endsWith('.youtube.com')) { return; }
    var player = document.querySelector('.html5-video-player');
    var video = player ? player.querySelector('video') : null;
    if (!video) { return; }
    if (player.classList.contains('ad-showing')) {
      if (!inAd) { inAd = true; wasMuted = video.muted; }
      video.muted = true;
      var skip = document.querySelector(
        '.ytp-ad-skip-button, .ytp-ad-skip-button-modern, .ytp-skip-ad-button');
      if (skip) { skip.click(); }
      if (isFinite(video.duration) && video.duration > 0 && video.duration < 180) {
        video.currentTime = video.duration;
      }
    } else if (inAd) {
      inAd = false;
      video.muted = wasMuted;
    }
  }

  function tick() { addStyle(); watchVideo(); }
  tick();
  setInterval(tick, 300);
})();
"""
}
