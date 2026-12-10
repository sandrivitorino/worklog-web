/*
 * Tela principal do Worklog. O estado vem da API; todo texto da pessoa entra na página por textContent
 * ou passa por esc() antes de virar HTML.
 */
(function () {
  'use strict';

  var $ = function (id) { return document.getElementById(id); };
  var esc = function (s) {
    return String(s == null ? '' : s).replace(/[&<>"']/g, function (c) {
      return { '&': '&amp;', '<': '&lt;', '>': '&gt;', '"': '&quot;', "'": '&#39;' }[c];
    });
  };

  var WEEKDAYS = ['Domingo', 'Segunda', 'Terça', 'Quarta', 'Quinta', 'Sexta', 'Sábado'];
  var MONTHS = ['janeiro', 'fevereiro', 'março', 'abril', 'maio', 'junho', 'julho', 'agosto', 'setembro',
    'outubro', 'novembro', 'dezembro'];
  var LABEL = { draft: 'Rascunho', ok: 'Publicado', dirty: 'Alterado' };

  var S = {
    me: null, entries: [], summary: null, settings: null, history: null,
    editing: false, busy: false, aiError: null, repos: [], justPublished: false
  };

  /* ---------- dados derivados ---------- */

  function today() {
    var days = S.history && S.history.days;
    var iso = days && days.length ? days[days.length - 1].day : new Date().toISOString().slice(0, 10);
    var p = iso.split('-');
    var y = +p[0], m = +p[1], d = +p[2];
    return { y: y, m: m, d: d, mm: p[1], dd: p[2], weekday: new Date(Date.UTC(y, m - 1, d)).getUTCDay() };
  }
  function hasText() { return !!(S.summary && S.summary.text && S.summary.text.trim()); }
  function hasEntries() { return S.entries.length > 0; }
  function state() {
    if (!S.summary || S.summary.status !== 'PUBLISHED') return 'draft';
    return S.summary.altered ? 'dirty' : 'ok';
  }
  function quotaLeft() { return S.summary ? S.summary.quotaMax - S.summary.quotaUsed : 3; }
  function installed() { return S.me && S.me.installation === 'ACTIVE'; }
  /* mesma limpeza de temas que o servidor faz (sem crase, sem quebra de linha) */
  function themes() {
    return ((S.summary && S.summary.themes) || []).map(function (t) {
      return String(t).replace(/`/g, '').replace(/\s+/g, ' ').trim();
    }).filter(Boolean);
  }
  function filePath() {
    var t = today();
    return 'logs/' + t.y + '/' + t.mm + '/' + t.y + '-' + t.mm + '-' + t.dd + '.md';
  }
  function commitMessage() {
    var t = today(), th = themes();
    return 'docs(worklog): resumo de ' + t.dd + '/' + t.mm + '/' + t.y + (th.length ? ' (' + th.slice(0, 2).join(', ') + ')' : '');
  }
  function level(n) { return n <= 0 ? 0 : n === 1 ? 1 : n === 2 ? 2 : n <= 4 ? 3 : 4; }

  /* ---------- desenho ---------- */

  function renderHero() {
    var t = today();
    $('dayTitle').textContent = WEEKDAYS[t.weekday] + ', ' + t.d + ' de ' + MONTHS[t.m - 1];
    var n = S.entries.length;
    $('count').textContent = n === 0 ? 'Nada registrado ainda.' : n === 1 ? 'Você registrou 1 coisa hoje.' : 'Você registrou ' + n + ' coisas hoje.';

    var days = (S.history && S.history.days) || [];
    var last = days.length - 1;
    // 10 colunas de 7 dias (domingo em cima); hoje fica na última coluna, na linha do dia da semana
    var todayIdx = 63 + t.weekday;
    var h = '';
    for (var i = 0; i < 70; i++) {
      var back = todayIdx - i;
      if (back < 0) { h += '<i data-f></i>'; continue; }
      var day = days[last - back];
      var l = day ? level(day.entries) : 0;
      h += '<i' + (back === 0 ? ' class="today"' : '') + (l ? ' data-l="' + l + '"' : '') + '></i>';
    }
    $('heat').innerHTML = h;
    var s = '';
    for (var k = 6; k >= 0; k--) {
      var dd = days[last - k];
      var lv = dd ? level(dd.entries) : 0;
      s += '<i' + (k === 0 ? ' class="today"' : '') + (lv ? ' data-l="' + lv + '"' : '') + '></i>';
    }
    $('strip').innerHTML = s;

    var streak = (S.history && S.history.streak) || 0;
    var streakText = streak === 0 ? 'Publique hoje para começar uma sequência'
      : streak === 1 ? '1 dia seguido' : streak + ' dias seguidos';
    $('heat').setAttribute('aria-label', 'Registros das últimas 10 semanas. ' + streakText + '.');
    var el = $('streak');
    el.innerHTML = '<svg viewBox="0 0 24 24" aria-hidden="true"><path d="M12 3c1 4 5 5.5 5 10a5 5 0 0 1-10 0c0-2 1-3 2-4 .3 1.2 1 2 2 2-.5-3 0-5 1-8Z"/></svg>';
    el.appendChild(document.createTextNode(streakText));
    if (streak === 0) el.setAttribute('data-zero', ''); else el.removeAttribute('data-zero');
  }

  function renderTimeline(toEnd) {
    var stage = $('stage');
    var keep = stage.scrollTop;
    if (!hasEntries()) {
      stage.innerHTML = '<div class="empty"><h2>Nada registrado hoje</h2><p>Escreva uma linha sobre o que você fez ou aprendeu. Ela já conta.</p></div>';
      return;
    }
    var items = S.entries.map(function (e) {
      return '<li class="node entry"><time>' + esc(e.time) + '</time><p>' + esc(e.text) + '</p>' +
        '<button class="del" type="button" data-id="' + esc(e.id) + '" aria-label="Apagar registro das ' + esc(e.time) + '">' +
        '<svg viewBox="0 0 24 24" aria-hidden="true"><path d="M4 7h16M10 11v6M14 11v6M6 7l1 12a2 2 0 0 0 2 2h6a2 2 0 0 0 2-2l1-12M9 7V4h6v3"/></svg></button></li>';
    }).join('');
    var sum = '';
    if (hasText()) {
      var st = state();
      sum = '<li class="node sumnode ' + (S.justPublished ? 'just' : '') + '" data-s="' + (st === 'ok' ? 'ok' : 'draft') + '">' +
        '<button class="sumbtn" type="button" id="sumbtn"><span class="sumhead">Resumo do dia <span class="pill" data-s="' + st + '">' + LABEL[st] + '</span>' +
        (S.summary.commitSha && st !== 'draft' ? '<code class="sha">' + esc(S.summary.commitSha.slice(0, 7)) + '</code>' : '') +
        '</span><span class="sumtext">' + esc(S.summary.text) + '</span></button></li>';
    }
    stage.innerHTML = '<ol class="timeline">' + items + sum + '</ol>';
    S.justPublished = false;
    stage.scrollTop = toEnd ? stage.scrollHeight : keep;
  }

  function renderConnect() {
    var inst = S.me ? S.me.installation : 'ACTIVE';
    $('connectCard').hidden = inst !== 'NONE';
    $('repoCard').hidden = inst !== 'NO_REPO';
    $('brokenCard').hidden = inst !== 'BROKEN';
    if (S.me) {
      $('installLink').href = S.me.installUrl;
      $('reinstallLink').href = S.me.installUrl;
    }
    var list = $('repoList');
    list.textContent = '';
    S.repos.forEach(function (r, i) {
      var li = document.createElement('li');
      var label = document.createElement('label');
      var input = document.createElement('input');
      input.type = 'radio'; input.name = 'repo'; input.value = r; input.id = 'repo' + i;
      label.appendChild(input);
      label.appendChild(document.createTextNode(r));
      li.appendChild(label);
      list.appendChild(li);
    });
    if (inst === 'NO_REPO' && S.repos.length === 0) {
      var empty = document.createElement('li');
      empty.textContent = 'Nenhum repositório liberado. Na instalação, escolha um repositório para o Worklog.';
      list.appendChild(empty);
    }
    $('useRepo').disabled = !list.querySelector('input:checked');
  }

  function renderSummaryPreview() {
    var md = '';
    var t = today();
    md += '<h3>' + WEEKDAYS[t.weekday] + ', ' + t.d + ' de ' + MONTHS[t.m - 1] + ' de ' + t.y + '</h3>';
    if (hasText()) {
      var text = S.summary.text.replace(/\r\n/g, '\n').trim();
      var lines = text.split('\n');
      if (lines.every(function (l) { return /^- /.test(l); })) {
        md += '<ul>' + lines.map(function (l) { return '<li>' + esc(l.slice(2)) + '</li>'; }).join('') + '</ul>';
      } else {
        md += text.split(/\n\s*\n/).map(function (p) { return '<p>' + esc(p.replace(/\s*\n\s*/g, ' ')) + '</p>'; }).join('');
      }
    } else {
      md += '<p class="ph">O resumo aparece aqui depois de gerado.</p>';
    }
    var th = themes();
    if (th.length) md += '<p><b>Temas:</b> ' + th.map(function (x) { return '<code>' + esc(x) + '</code>'; }).join(' ') + '</p>';
    if (S.settings && S.settings.includeEntries && hasEntries()) {
      md += '<details open><summary>Registros do dia (' + S.entries.length + ')</summary><ul>' +
        S.entries.map(function (e) { return '<li><code>' + esc(e.time) + '</code> ' + esc(String(e.text).replace(/\s+/g, ' ')) + '</li>'; }).join('') +
        '</ul></details>';
    }
    md += '<p class="foot">Gerado pelo Worklog</p>';
    $('md').innerHTML = md;
    $('filePath').textContent = ((S.me && S.me.repo) || 'seu-repositório') + ' / ' + filePath();
    $('commit').textContent = commitMessage();
  }

  function renderSide() {
    var st = state();
    $('pill').dataset.s = st;
    $('pill').textContent = LABEL[st];
    $('tabDot').dataset.s = st === 'ok' ? 'ok' : 'draft';

    var dt = $('draftText');
    dt.classList.toggle('placeholder', !hasText());
    dt.textContent = hasText() ? S.summary.text
      : hasEntries() ? 'Gere o resumo com a IA ou escreva o seu.' : 'Registre o que fez hoje e o resumo aparece aqui.';
    dt.hidden = S.editing;
    $('draftEdit').hidden = !S.editing;
    $('edit').textContent = S.editing ? 'Salvar' : 'Editar';

    var themesEl = $('themes');
    themesEl.textContent = '';
    themes().forEach(function (x) { var li = document.createElement('li'); li.textContent = x; themesEl.appendChild(li); });

    var used = S.summary ? S.summary.quotaUsed : 0, max = S.summary ? S.summary.quotaMax : 3, left = max - used;
    var dots = '';
    for (var i = 0; i < max; i++) dots += '<i class="' + (i < used ? 'on' : '') + '"></i>';
    $('dots').innerHTML = dots;
    $('quota').textContent = left > 0 ? (left === 1 ? 'Resta 1 resumo' : 'Restam ' + left + ' resumos') + ' com IA hoje'
      : 'Os resumos com IA de hoje acabaram. Você ainda pode editar o texto.';

    var showPlain = hasEntries() && (S.aiError || (left <= 0 && !hasText()));
    $('aiNotice').hidden = !showPlain;
    $('aiNoticeText').textContent = S.aiError ? S.aiError : 'Sem resumos com IA por hoje.';

    $('gen').disabled = S.busy || !hasEntries() || left <= 0;
    $('edit').disabled = S.busy || (!hasEntries() && !hasText());
    $('pub').disabled = S.busy || !hasText() || st === 'ok' || !installed();
    $('pub').textContent = st === 'ok' ? 'Publicado' : 'Publicar';
    $('plain').disabled = S.busy;

    renderPrefs();
    renderSummaryPreview();
  }

  function renderPrefs() {
    if (!S.settings) return;
    $('incl').checked = !!S.settings.includeEntries;
    var auto = $('auto');
    var times = [];
    // até 23:00 (o servidor recusa depois disso: um atraso do agendador poderia passar da meia-noite)
    for (var h = 18; h <= 22; h++) ['00', '15', '30', '45'].forEach(function (mm) { times.push(h + ':' + mm); });
    times.push('23:00');
    if (times.indexOf(S.settings.publishTime) < 0) times.unshift(S.settings.publishTime);
    if (!auto.options.length || auto.dataset.built !== times.join()) {
      auto.innerHTML = '<option value="">Desligado</option>' + times.map(function (x) { return '<option>' + esc(x) + '</option>'; }).join('');
      auto.dataset.built = times.join();
    }
    auto.value = S.settings.autoPublish ? S.settings.publishTime : '';
    var confirmed = S.me && S.me.firstPublishConfirmed;
    $('autoNote').textContent = !confirmed ? 'Só depois da sua primeira publicação.'
      : S.settings.autoPublish ? 'Ativo: publica às ' + S.settings.publishTime + ' se você não publicar antes.' : 'Desligado.';

    var zone = $('zone');
    if (!zone.options.length) {
      var zones = [];
      try { zones = Intl.supportedValuesOf('timeZone'); } catch (e) { zones = []; }
      var browser = Intl.DateTimeFormat().resolvedOptions().timeZone;
      [S.settings.zone, browser, 'America/Sao_Paulo'].forEach(function (z) { if (z && zones.indexOf(z) < 0) zones.push(z); });
      zones.forEach(function (z) { var o = document.createElement('option'); o.value = z; o.textContent = z.replace(/_/g, ' '); zone.appendChild(o); });
    }
    zone.value = S.settings.zone;
  }

  function renderAccount() {
    if (!S.me) return;
    var initial = (S.me.login || '·').charAt(0);
    $('avatar').textContent = initial;
    $('avatar').setAttribute('aria-label', 'Conta de @' + S.me.login);
    $('commitAvatar').textContent = initial;
    $('aLogin').textContent = '@' + S.me.login;
    $('aRepo').textContent = S.me.repo ? 'Repositório: ' + S.me.repo : 'Nenhum repositório conectado.';
  }

  function render(toEnd) { renderHero(); renderTimeline(toEnd); renderConnect(); renderSide(); renderAccount(); }

  /* ---------- aviso ---------- */

  var toastTimer;
  function toast(text, link) {
    var t = $('toast');
    t.textContent = '';
    var span = document.createElement('span');
    span.textContent = text;
    t.appendChild(span);
    if (link) {
      var a = document.createElement('a');
      a.href = link.href; a.textContent = link.text; a.target = '_blank'; a.rel = 'noopener';
      t.appendChild(a);
    }
    t.classList.add('show');
    clearTimeout(toastTimer);
    toastTimer = setTimeout(function () { t.classList.remove('show'); }, 5000);
  }
  function fail(e) { toast(e && e.message ? e.message : 'Algo deu errado. Tente de novo.'); }

  /* ---------- carregar ---------- */

  function reload(parts) {
    var calls = parts.map(function (p) { return Api[p](); });
    return Promise.all(calls).then(function (res) {
      parts.forEach(function (p, i) { S[p] = res[i]; });
    });
  }
  function loadRepos() {
    return Api.repos().then(function (r) { S.repos = r || []; }).catch(function (e) {
      S.repos = [];
      if (e.code === 'INSTALLATION_BROKEN') return reload(['me']);
      fail(e);
    });
  }

  /* ---------- ações ---------- */

  function setBusy(b) { S.busy = b; renderSide(); }

  function send() {
    var v = $('msg').value.trim();
    if (!v || S.busy) return;
    $('send').disabled = true;
    Api.addEntry(v).then(function (entry) {
      S.entries.push(entry);
      $('msg').value = ''; $('msg').style.height = 'auto'; updateCounter();
      return reload(['summary', 'history']);
    }).then(function () { render(true); }).catch(function (e) {
      fail(e);
      $('send').disabled = !$('msg').value.trim();
    });
  }

  function generate(mode) {
    if (S.editing) return;
    $('draftCard').classList.add('loading');
    setBusy(true);
    Api.generate(mode).then(function (summary) {
      S.summary = summary;
      S.aiError = null;
    }).catch(function (e) {
      if (e.code === 'AI_QUOTA' || e.code === 'AI_UNAVAILABLE') {
        S.aiError = e.message;
        return reload(['summary']);
      }
      fail(e);
    }).then(function () {
      $('draftCard').classList.remove('loading');
      S.busy = false;
      render(true);
    });
  }

  function saveEdit() {
    var v = $('draftEdit').value.trim();
    if (!v || (hasText() && v === S.summary.text)) {
      S.editing = false;
      renderSide();
      return Promise.resolve();
    }
    setBusy(true);
    return Api.editSummary(v).then(function (summary) {
      S.summary = summary;
      S.editing = false;
    }).catch(fail).then(function () { S.busy = false; render(); });
  }

  function doPublish(confirmFirst) {
    setBusy(true);
    var repo = S.me && S.me.repo;
    Api.publish(confirmFirst).then(function (out) {
      S.justPublished = !out.alreadyUpToDate;
      return reload(['me', 'summary', 'history']).then(function () {
        if (out.alreadyUpToDate) {
          toast('Já estava publicado.');
        } else {
          toast('Publicado em ' + repo, { href: 'https://github.com/' + repo + '/commit/' + encodeURIComponent(out.commitSha), text: 'Ver commit' });
        }
      });
    }).catch(function (e) {
      if (e.code === 'FIRST_PUBLISH_CONFIRMATION_REQUIRED') { openConfirm(); return; }
      if (e.code === 'INSTALLATION_BROKEN' || e.code === 'NO_INSTALLATION' || e.code === 'REPO_UNAVAILABLE') {
        fail(e);
        return reload(['me']).then(function () { return S.me.installation === 'NO_REPO' ? loadRepos() : null; });
      }
      fail(e);
    }).then(function () { S.busy = false; render(true); });
  }

  function openConfirm() {
    $('cRepo').textContent = (S.me && S.me.repo) || '';
    $('cPath').textContent = filePath();
    $('confirm').showModal();
  }

  function saveSettings(change) {
    var next = Object.assign({}, S.settings, change);
    Api.saveSettings(next).then(function (s) {
      S.settings = s;
      return reload(['summary', 'history']);
    }).catch(function (e) { fail(e); }).then(function () { render(); });
  }

  function updateCounter() {
    var n = $('msg').value.length;
    $('counter').textContent = n > 1800 ? n + ' de 2000 caracteres' : '';
  }

  /* ---------- eventos ---------- */

  $('composer').addEventListener('submit', function (e) { e.preventDefault(); send(); });
  $('msg').addEventListener('input', function (e) {
    e.target.style.height = 'auto';
    e.target.style.height = Math.min(e.target.scrollHeight, 140) + 'px';
    $('send').disabled = !e.target.value.trim();
    updateCounter();
  });
  $('msg').addEventListener('keydown', function (e) {
    if (e.key === 'Enter' && !e.shiftKey && matchMedia('(pointer:fine)').matches) { e.preventDefault(); send(); }
  });
  $('chips').addEventListener('click', function (e) {
    var b = e.target.closest('.chip-b');
    if (!b) return;
    $('msg').value = b.textContent + ' ';
    $('msg').dispatchEvent(new Event('input'));
    $('msg').focus();
  });
  $('stage').addEventListener('click', function (e) {
    var d = e.target.closest('.del');
    if (d) {
      d.disabled = true;
      Api.deleteEntry(d.dataset.id).then(function () {
        return reload(['entries', 'summary', 'history']);
      }).then(function () { render(); toast('Registro apagado'); }).catch(function (err) { d.disabled = false; fail(err); });
      return;
    }
    if (e.target.closest('#sumbtn')) document.querySelector('[data-tab=panel-side]').click();
  });

  $('gen').addEventListener('click', function () { generate('ai'); });
  $('plain').addEventListener('click', function () { generate('plain'); });
  $('edit').addEventListener('click', function () {
    if (!S.editing) {
      $('draftEdit').value = hasText() ? S.summary.text : '';
      S.editing = true;
      renderSide();
      $('draftEdit').focus();
    } else {
      saveEdit();
    }
  });
  $('pub').addEventListener('click', function () {
    var go = function () {
      if (!hasText()) return;
      if (S.me && !S.me.firstPublishConfirmed) openConfirm(); else doPublish(false);
    };
    if (S.editing) saveEdit().then(go); else go();
  });
  $('cNo').addEventListener('click', function () { $('confirm').close(); });
  $('cYes').addEventListener('click', function () { $('confirm').close(); doPublish(true); });

  $('incl').addEventListener('change', function (e) { saveSettings({ includeEntries: e.target.checked }); });
  $('auto').addEventListener('change', function (e) {
    var v = e.target.value;
    saveSettings(v ? { autoPublish: true, publishTime: v } : { autoPublish: false });
  });
  $('zone').addEventListener('change', function (e) { saveSettings({ zone: e.target.value }); });

  $('repoList').addEventListener('change', function () { $('useRepo').disabled = false; });
  $('useRepo').addEventListener('click', function () {
    var picked = $('repoList').querySelector('input:checked');
    if (!picked) return;
    $('useRepo').disabled = true;
    Api.chooseRepo(picked.value).then(function () { return reload(['me']); })
      .then(function () { render(); toast('Repositório conectado: ' + picked.value); })
      .catch(function (e) { $('useRepo').disabled = false; fail(e); });
  });

  $('avatar').addEventListener('click', function () { $('account').showModal(); });
  $('aClose').addEventListener('click', function () { $('account').close(); });
  $('logout').addEventListener('click', function () {
    Api.logout().catch(function () { /* a sessao pode ja ter acabado */ })
      .then(function () { location.href = '/login.html?logout'; });
  });
  $('deleteAccount').addEventListener('click', function () { $('account').close(); $('confirmDelete').showModal(); });
  $('dNo').addEventListener('click', function () { $('confirmDelete').close(); });
  $('dYes').addEventListener('click', function () {
    $('dYes').disabled = true;
    Api.deleteMe().then(function () { location.href = '/login.html?conta-apagada'; })
      .catch(function (e) { $('dYes').disabled = false; $('confirmDelete').close(); fail(e); });
  });

  document.querySelectorAll('.tabs button').forEach(function (b) {
    b.addEventListener('click', function () {
      document.querySelectorAll('.tabs button').forEach(function (x) { x.setAttribute('aria-selected', String(x === b)); });
      $('panel-today').classList.toggle('is-active', b.dataset.tab === 'panel-today');
      $('panel-side').classList.toggle('is-active', b.dataset.tab === 'panel-side');
    });
  });

  if (matchMedia('(max-width:819px)').matches) $('gh').open = false;

  /* ---------- início ---------- */

  var params = new URLSearchParams(location.search);
  reload(['me', 'entries', 'summary', 'settings', 'history']).then(function () {
    return S.me.installation === 'NO_REPO' ? loadRepos() : null;
  }).then(function () {
    render(true);
    // No celular, quem ainda precisa conectar o repositório começa na aba onde está esse cartão.
    if (S.me.installation !== 'ACTIVE' && matchMedia('(max-width:819px)').matches) {
      document.querySelector('[data-tab=panel-side]').click();
    }
    if (params.get('instalacao') === 'erro') {
      toast('Não foi possível confirmar a instalação. Tente de novo.');
      history.replaceState(null, '', '/');
    }
  }).catch(fail);
})();
