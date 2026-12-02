/*
 * Titulo da tela de entrada. Mostra "Seu GitHub vazio mente.", troca uma vez para
 * "Voce nao parou. Seu GitHub parou." depois de ~3 s e depois alterna devagar (~6 s cada).
 *
 * Acessibilidade:
 * - a copia animada e decorativa (aria-hidden); o <h1> tem um texto fixo para leitores de tela;
 * - pausa com o mouse em cima do titulo, com o foco do teclado dentro da pagina e com a aba escondida;
 * - com "reduzir movimento" ligado no sistema, fica so a primeira frase, sem animacao.
 */
(function () {
  'use strict';

  var h1 = document.querySelector('.headline');
  var swap = h1 && h1.querySelector('.swap');
  if (!swap) return;

  var firstMs = Number(swap.dataset.firstMs) || 3000;
  var everyMs = Number(swap.dataset.everyMs) || 6000;
  var reduce = matchMedia('(prefers-reduced-motion: reduce)');
  var pausedBy = { hover: false, focus: false, hidden: false };
  var timer = null;
  var swappedOnce = false;

  function isPaused() { return pausedBy.hover || pausedBy.focus || pausedBy.hidden; }

  function show(phase) { h1.dataset.phase = phase; }

  function stop() {
    clearTimeout(timer);
    timer = null;
  }

  function schedule(ms) {
    stop();
    if (isPaused() || reduce.matches) return;
    timer = setTimeout(function () {
      swappedOnce = true;
      show(h1.dataset.phase === 'b' ? 'a' : 'b');
      schedule(everyMs);
    }, ms);
  }

  function setPaused(reason, on) {
    var was = isPaused();
    pausedBy[reason] = on;
    if (isPaused()) stop();
    else if (was) schedule(swappedOnce ? everyMs : firstMs);
  }

  var hoverArea = h1.closest('.intro') || h1;
  hoverArea.addEventListener('mouseenter', function () { setPaused('hover', true); });
  hoverArea.addEventListener('mouseleave', function () { setPaused('hover', false); });

  // Quem navega pelo teclado (por exemplo, ate o botao "Entrar com GitHub") nao ve o titulo mudando.
  var main = document.querySelector('main') || document.body;
  main.addEventListener('focusin', function () { setPaused('focus', true); });
  main.addEventListener('focusout', function (e) {
    if (!main.contains(e.relatedTarget)) setPaused('focus', false);
  });

  document.addEventListener('visibilitychange', function () { setPaused('hidden', document.hidden); });

  function onReduceChange() {
    if (reduce.matches) {
      stop();
      show('a');
    } else {
      schedule(swappedOnce ? everyMs : firstMs);
    }
  }
  if (reduce.addEventListener) reduce.addEventListener('change', onReduceChange);
  else if (reduce.addListener) reduce.addListener(onReduceChange);

  show('a');
  schedule(firstMs);
})();
