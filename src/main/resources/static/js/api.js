/*
 * Chamadas a API do Worklog.
 * - CSRF: le o cookie XSRF-TOKEN e devolve o valor no cabecalho X-XSRF-TOKEN em toda chamada que muda dados.
 * - 401: a sessao acabou, volta para a entrada.
 * - Erro: vira ApiError com o codigo do servidor e uma mensagem em pt-BR para mostrar.
 */
(function (global) {
  'use strict';

  function ApiError(code, message, status) {
    this.code = code;
    this.message = message;
    this.status = status;
  }

  var FALLBACK = {
    NETWORK: 'Sem conexão com o Worklog. Confira a internet e tente de novo.',
    FORBIDDEN: 'Não foi possível confirmar o pedido. Recarregue a página e tente de novo.'
  };

  function xsrfToken() {
    var m = document.cookie.match(/(?:^|;\s*)XSRF-TOKEN=([^;]*)/);
    return m ? decodeURIComponent(m[1]) : null;
  }

  function request(method, url, body) {
    var headers = { 'Accept': 'application/json' };
    if (body !== undefined) headers['Content-Type'] = 'application/json';
    if (method !== 'GET') {
      var t = xsrfToken();
      if (t) headers['X-XSRF-TOKEN'] = t;
    }
    return fetch(url, {
      method: method,
      headers: headers,
      credentials: 'same-origin',
      // JSON.stringify monta o corpo: texto da pessoa nunca e concatenado em JSON
      body: body === undefined ? undefined : JSON.stringify(body)
    }).catch(function () {
      throw new ApiError('NETWORK', FALLBACK.NETWORK, 0);
    }).then(function (res) {
      if (res.status === 401) {
        location.href = '/login.html';
        throw new ApiError('UNAUTHENTICATED', 'Entre de novo para continuar.', 401);
      }
      if (res.status === 204) return null;
      return res.text().then(function (txt) {
        var data = null;
        try { data = txt ? JSON.parse(txt) : null; } catch (e) { data = null; }
        if (!res.ok) {
          var code = (data && data.code) || (res.status === 403 ? 'FORBIDDEN' : 'HTTP_' + res.status);
          var msg = (data && data.message) || FALLBACK[code] || 'Algo deu errado. Tente de novo.';
          throw new ApiError(code, msg, res.status);
        }
        return data;
      });
    });
  }

  global.Api = {
    ApiError: ApiError,
    me: function () { return request('GET', '/api/me'); },
    deleteMe: function () { return request('DELETE', '/api/me'); },
    logout: function () { return request('POST', '/logout'); },
    repos: function () { return request('GET', '/api/repos'); },
    chooseRepo: function (name) { return request('PUT', '/api/repo', { repoFullName: name }); },
    entries: function () { return request('GET', '/api/entries/today'); },
    addEntry: function (text) { return request('POST', '/api/entries', { text: text }); },
    deleteEntry: function (id) { return request('DELETE', '/api/entries/' + encodeURIComponent(id)); },
    summary: function () { return request('GET', '/api/summary/today'); },
    generate: function (mode) { return request('POST', '/api/summary/today/generate?mode=' + encodeURIComponent(mode)); },
    editSummary: function (text) { return request('PUT', '/api/summary/today', { text: text }); },
    publish: function (confirmFirst) { return request('POST', '/api/summary/today/publish', { confirmFirst: !!confirmFirst }); },
    settings: function () { return request('GET', '/api/settings'); },
    saveSettings: function (s) { return request('PUT', '/api/settings', s); },
    history: function () { return request('GET', '/api/history'); }
  };
})(window);
