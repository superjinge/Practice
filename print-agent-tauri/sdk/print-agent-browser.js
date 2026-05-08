;(function (global) {
  'use strict';

  function withTimeout(ms) {
    var ctrl = new AbortController();
    var timer = setTimeout(function () {
      ctrl.abort();
    }, ms);
    return {
      signal: ctrl.signal,
      cleanup: function () {
        clearTimeout(timer);
      },
    };
  }

  function normalizeError(err) {
    if (!err) return 'unknown error';
    if (err.name === 'AbortError') return 'request timeout';
    return err.message || String(err);
  }

  function buildUrl(baseUrl, path) {
    return String(baseUrl).replace(/\/+$/, '') + path;
  }

  function PrintAgentClient(options) {
    options = options || {};
    this.baseUrl = options.baseUrl || 'http://127.0.0.1:17890';
    this.timeoutMs = Number(options.timeoutMs || 3000);
  }

  PrintAgentClient.prototype._request = async function (path, init, timeoutMs) {
    var cfg = init || {};
    var t = withTimeout(timeoutMs || this.timeoutMs);
    try {
      var resp = await fetch(buildUrl(this.baseUrl, path), {
        method: cfg.method || 'GET',
        headers: cfg.headers || {},
        body: cfg.body,
        signal: t.signal,
      });

      var data;
      var text = await resp.text();
      try {
        data = text ? JSON.parse(text) : {};
      } catch (_) {
        data = { raw: text };
      }

      if (!resp.ok) {
        var msg = (data && data.error) || resp.statusText || 'request failed';
        var e = new Error(msg);
        e.status = resp.status;
        e.payload = data;
        throw e;
      }
      return data;
    } finally {
      t.cleanup();
    }
  };

  PrintAgentClient.prototype.health = function () {
    return this._request('/health');
  };

  PrintAgentClient.prototype.ready = function () {
    return this._request('/ready');
  };

  PrintAgentClient.prototype.listPrinters = function () {
    return this._request('/printers');
  };

  PrintAgentClient.prototype.printPdfBase64 = function (pdfBase64, printerName) {
    return this._request(
      '/v1/print-pdf',
      {
        method: 'POST',
        headers: { 'Content-Type': 'application/json' },
        body: JSON.stringify({
          pdf_base64: pdfBase64,
          printer_name: printerName || undefined,
        }),
      },
      120000
    );
  };

  PrintAgentClient.prototype.printPdfBytes = function (arrayBuffer, printerName) {
    var path = '/v1/print-pdf' + (printerName ? '?printer=' + encodeURIComponent(printerName) : '');
    return this._request(
      path,
      {
        method: 'POST',
        headers: { 'Content-Type': 'application/pdf' },
        body: arrayBuffer,
      },
      120000
    );
  };

  PrintAgentClient.prototype.fetchAndPrint = function (payload) {
    return this._request(
      '/v1/fetch-and-print',
      {
        method: 'POST',
        headers: { 'Content-Type': 'application/json' },
        body: JSON.stringify(payload || {}),
      },
      120000
    );
  };

  PrintAgentClient.detect = async function (options) {
    options = options || {};
    var ports = options.ports || [17890, 17891];
    var timeoutMs = Number(options.timeoutMs || 1200);
    var lastError = '';

    for (var i = 0; i < ports.length; i += 1) {
      var port = ports[i];
      var client = new PrintAgentClient({
        baseUrl: 'http://127.0.0.1:' + port,
        timeoutMs: timeoutMs,
      });
      try {
        var ready = await client.ready();
        if (ready && ready.ok) {
          return { ok: true, port: port, baseUrl: client.baseUrl, ready: ready };
        }
        lastError = 'port ' + port + ' not ready';
      } catch (e) {
        lastError = normalizeError(e);
      }
    }

    return { ok: false, error: lastError || 'agent not found' };
  };

  PrintAgentClient.normalizeError = normalizeError;
  global.PrintAgentClient = PrintAgentClient;
})(typeof window !== 'undefined' ? window : globalThis);
