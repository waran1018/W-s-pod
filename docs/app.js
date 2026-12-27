/* W's pod download page — data lives in releases.js; this file only renders it. */
(function () {
  'use strict';

  var site = window.WSPOD_SITE;
  if (!site || !Array.isArray(site.releases) || site.releases.length === 0) return;

  var releases = site.releases.slice();
  var latest = releases.find(function (r) { return r.version === site.latest; }) || releases[0];
  var tabsEl = document.getElementById('releaseTabs');
  var panelEl = document.getElementById('releasePanel');
  var activeVersion = latest.version;

  function all(selector) { return Array.prototype.slice.call(document.querySelectorAll(selector)); }

  function githubBase() {
    var repo = (site.repo || '').trim().replace(/^\/+|\/+$/g, '');
    return repo ? 'https://github.com/' + repo : 'https://github.com';
  }

  function downloadUrl(release) {
    var d = release && release.download;
    if (!d) return '';
    if (d.url && String(d.url).trim()) return String(d.url).trim();
    var repo = (site.repo || '').trim().replace(/^\/+|\/+$/g, '');
    if (!repo || !d.file) return '';
    return 'https://github.com/' + repo + '/releases/download/' + encodeURIComponent(release.version) + '/' + encodeURIComponent(d.file);
  }

  function syncLinks() {
    all('.js-github').forEach(function (a) { a.href = githubBase(); });
    all('.js-donation').forEach(function (a) { if (site.donation) a.href = site.donation; });

    var d = latest.download || {};
    var url = downloadUrl(latest);
    var fileName = d.file || ('Wspod-' + latest.version + '-debug.apk');
    all('.js-download').forEach(function (a) {
      if (url) {
        a.href = url;
        if (d.file) a.setAttribute('download', d.file);
        a.removeAttribute('aria-disabled');
      } else {
        a.href = '#changelog';
        a.setAttribute('aria-disabled', 'true');
      }
    });

    all('.js-latest-version').forEach(function (el) { el.textContent = latest.version; });
    all('.js-latest-size').forEach(function (el) { el.textContent = d.size || '—'; });
    all('.js-latest-code').forEach(function (el) { el.textContent = latest.code != null ? String(latest.code) : '—'; });
    all('.js-latest-file').forEach(function (el) { el.textContent = fileName; });
    all('.js-latest-download-label').forEach(function (el) { el.textContent = d.label || 'Android 版 · APK'; });
    all('.js-latest-sha').forEach(function (el) { el.textContent = d.sha256 || '暂无校验值'; });

    var checksum = document.querySelector('.js-checksum');
    if (checksum && !d.sha256) checksum.hidden = true;

    var year = document.getElementById('year');
    if (year) year.textContent = String(new Date().getFullYear());
  }

  function make(tag, className, text) {
    var node = document.createElement(tag);
    if (className) node.className = className;
    if (text != null) node.textContent = text;
    return node;
  }

  function renderTabs() {
    tabsEl.textContent = '';
    releases.forEach(function (r, index) {
      var tab = make('button', 'release-tab');
      tab.type = 'button';
      tab.id = 'release-tab-' + index;
      tab.setAttribute('role', 'tab');
      tab.setAttribute('aria-controls', 'releasePanel');
      tab.setAttribute('aria-selected', r.version === activeVersion ? 'true' : 'false');
      tab.tabIndex = r.version === activeVersion ? 0 : -1;
      tab.dataset.version = r.version;
      tab.appendChild(make('span', 'tab-version', r.version));
      tab.appendChild(make('span', 'tab-title', r.title || '更新'));
      tab.addEventListener('click', function () { selectVersion(r.version, false); });
      tabsEl.appendChild(tab);
    });
  }

  function renderPanel(release, index) {
    var d = release.download || {};
    panelEl.setAttribute('aria-labelledby', 'release-tab-' + index);
    panelEl.setAttribute('data-version', release.version);
    panelEl.textContent = '';

    var sheet = make('article', 'release-sheet');
    var stamp = make('div', 'release-stamp');
    stamp.appendChild(make('div', 'release-number', release.version));
    stamp.appendChild(make('div', 'release-kicker', release.version === latest.version ? 'LATEST RELEASE' : 'RELEASE ARCHIVE'));
    stamp.appendChild(make('div', 'release-code', 'BUILD ' + (release.code != null ? release.code : '—')));

    var body = make('div', 'release-body');
    var topline = make('div', 'release-topline');
    var time = make('time', '', release.date || '');
    if (release.date) time.dateTime = release.date;
    topline.appendChild(time);
    if (release.version === latest.version) {
      topline.appendChild(make('span', 'release-current', '最新版本'));
    }
    if (release.code != null) topline.appendChild(make('span', '', 'VERSION CODE ' + release.code));
    body.appendChild(topline);
    body.appendChild(make('h3', '', release.title || release.version));
    if (release.summary) body.appendChild(make('p', 'release-summary', release.summary));

    if (Array.isArray(release.changes) && release.changes.length) {
      var list = make('ul', 'release-changes');
      release.changes.forEach(function (change) {
        list.appendChild(make('li', '', change));
      });
      body.appendChild(list);
    }

    var actions = make('div', 'release-actions');
    var url = downloadUrl(release);
    if (url) {
      var link = make('a', 'release-download');
      link.href = url;
      if (d.file) link.setAttribute('download', d.file);
      link.appendChild(make('span', '', '下载此版本'));
      link.appendChild(make('small', '', release.version + ' · ' + (d.size || 'APK')));
      actions.appendChild(link);
      if (d.sha256) {
        actions.appendChild(make('span', 'release-note', 'SHA-256 可在下载区展开查看'));
      }
    } else {
      actions.appendChild(make('span', 'release-note', '这个版本只保留更新日志。'));
    }
    body.appendChild(actions);

    sheet.appendChild(stamp);
    sheet.appendChild(body);
    panelEl.appendChild(sheet);
  }

  function selectVersion(version, focusTab) {
    var index = releases.findIndex(function (r) { return r.version === version; });
    if (index < 0) return;
    activeVersion = version;
    var tabs = all('#releaseTabs [role="tab"]');
    tabs.forEach(function (tab) {
      var selected = tab.dataset.version === version;
      tab.setAttribute('aria-selected', selected ? 'true' : 'false');
      tab.tabIndex = selected ? 0 : -1;
      if (selected) {
        tab.scrollIntoView({ block: 'nearest', inline: 'nearest', behavior: 'auto' });
      }
    });
    renderPanel(releases[index], index);
    if (focusTab) {
      var current = document.getElementById('release-tab-' + index);
      if (current) current.focus({ preventScroll: true });
    }
  }

  tabsEl.addEventListener('keydown', function (event) {
    var tabs = all('#releaseTabs [role="tab"]');
    var currentIndex = tabs.indexOf(document.activeElement);
    if (currentIndex < 0) return;
    var nextIndex = currentIndex;
    if (event.key === 'ArrowRight') nextIndex = (currentIndex + 1) % tabs.length;
    else if (event.key === 'ArrowLeft') nextIndex = (currentIndex - 1 + tabs.length) % tabs.length;
    else if (event.key === 'Home') nextIndex = 0;
    else if (event.key === 'End') nextIndex = tabs.length - 1;
    else return;
    event.preventDefault();
    selectVersion(tabs[nextIndex].dataset.version, true);
  });

  syncLinks();
  renderTabs();
  var latestIndex = releases.indexOf(latest);
  renderPanel(latest, Math.max(0, latestIndex));
})();
