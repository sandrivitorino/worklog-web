/* Tema claro/escuro: segue o sistema na primeira visita e lembra a escolha da pessoa. */
(function () {
  var t;
  try { t = localStorage.getItem('wl-theme'); } catch (e) { /* navegacao privada */ }
  if (!t) t = matchMedia('(prefers-color-scheme:dark)').matches ? 'dark' : 'light';
  document.documentElement.dataset.theme = t;
  document.addEventListener('DOMContentLoaded', function () {
    var btn = document.getElementById('themeBtn');
    if (!btn) return;
    btn.addEventListener('click', function () {
      t = t === 'dark' ? 'light' : 'dark';
      document.documentElement.dataset.theme = t;
      try { localStorage.setItem('wl-theme', t); } catch (e) { /* ignora */ }
    });
  });
})();
