// SPDX-License-Identifier: GPL-3.0-or-later
(function () {
  "use strict";

  const CONFIG = "__VC_CONFIG__";
  const bridge = window.voucherCheckBridge;
  if (!bridge || window.__voucherCheckInstalled) {
    return;
  }
  window.__voucherCheckInstalled = true;

  const selectors = CONFIG.selectors;
  const SCAN_DELAY_MS = 100;
  // Anti-captcha guard: the bridge never reads, writes or reacts to anything inside these elements.
  const OFF_LIMITS = [
    '[class*="captcha" i]',
    '[id*="captcha" i]',
    '[name*="captcha" i]',
    '[src*="captcha" i]',
    '[data-sitekey]',
    ".g-recaptcha",
    'iframe[src*="recaptcha" i]',
    '[id*="incapsula" i]',
  ].join(",");
  // Elements whose click counts as the user submitting the form. Used only to arm result detection.
  const SUBMIT_LIKE = 'button, input[type="submit"], input[type="button"], input[type="image"], [role="button"], a[href]';
  const AMOUNT = "(?:\\d{1,3}(?:\\.\\d{3})+|\\d+),\\d{2}";
  const CURRENCY_AMOUNT = new RegExp("(?:€|EUR)\\s*" + AMOUNT + "|" + AMOUNT + "\\s*(?:€|EUR)", "i");
  const LABELLED_AMOUNT = new RegExp("(?:Rest|Aktuelles |Verbleibendes )?Guthaben\\s*:?\\s*(" + CURRENCY_AMOUNT.source + ")", "i");

  let armed = false;
  let readyReported = false;
  let baseline = null;
  let lastError = null;
  let lastHref = location.href;
  let scanTimer = null;

  function post(message) {
    bridge.postMessage(JSON.stringify(message));
  }

  function isOffLimits(element) {
    return element.closest(OFF_LIMITS) !== null;
  }

  function isShown(element) {
    return element.getClientRects().length > 0;
  }

  function normalized(text) {
    return text.replace(/\s+/g, " ").trim();
  }

  function shownText(element) {
    if (!element || isOffLimits(element) || !isShown(element)) {
      return "";
    }
    return normalized(element.textContent || "");
  }

  function optionalText(selector) {
    return selector ? shownText(document.querySelector(selector)) : "";
  }

  function visibleTextOutsideOffLimits(root) {
    const walker = document.createTreeWalker(root, NodeFilter.SHOW_TEXT, {
      acceptNode(node) {
        const parent = node.parentElement;
        return parent && !isOffLimits(parent) && isShown(parent) ? NodeFilter.FILTER_ACCEPT : NodeFilter.FILTER_REJECT;
      },
    });
    const parts = [];
    for (let node = walker.nextNode(); node; node = walker.nextNode()) {
      parts.push(node.nodeValue);
    }
    return normalized(parts.join(" "));
  }

  function locateFields() {
    const wanted = selectors.pinField ? selectors.numberFields.concat(selectors.pinField) : selectors.numberFields;
    const found = [];
    const missing = [];
    wanted.forEach(function (selector) {
      const element = document.querySelector(selector);
      const usable = element instanceof HTMLInputElement && !element.disabled && !element.readOnly && !isOffLimits(element);
      if (usable) {
        found.push(element);
      } else {
        missing.push(selector);
      }
    });
    return { numbers: found.slice(0, selectors.numberFields.length), pin: selectors.pinField ? found[found.length - 1] : null, missing: missing };
  }

  function setNativeValue(input, value) {
    const setter = Object.getOwnPropertyDescriptor(HTMLInputElement.prototype, "value").set;
    setter.call(input, value);
    input.dispatchEvent(new Event("input", { bubbles: true }));
    input.dispatchEvent(new Event("change", { bubbles: true }));
  }

  function readBalance() {
    if (selectors.balance) {
      return optionalText(selectors.balance);
    }
    const table = selectors.balanceTable;
    const rows = document.querySelectorAll(table.rows);
    for (let i = 0; i < rows.length; i++) {
      const label = rows[i].querySelector(table.label);
      if (label && shownText(label).includes(table.labelText)) {
        const value = shownText(rows[i].querySelector(table.value));
        if (value) {
          return value;
        }
      }
    }
    return "";
  }

  function readStructuredResult() {
    if (!selectors.resultContainer) {
      return null;
    }
    const container = document.querySelector(selectors.resultContainer);
    if (!container || isOffLimits(container) || !isShown(container)) {
      return null;
    }
    const balance = readBalance();
    if (!balance) {
      return null;
    }
    return { node: container, balance: balance, status: optionalText(selectors.status), expiry: optionalText(selectors.expiry) };
  }

  function readTextFallback() {
    const container = selectors.resultContainer ? document.querySelector(selectors.resultContainer) : null;
    if (container && !isOffLimits(container) && isShown(container)) {
      const inContainer = CURRENCY_AMOUNT.exec(visibleTextOutsideOffLimits(container));
      if (inContainer) {
        return { node: container, balance: inContainer[0], status: "", expiry: "" };
      }
    }
    if (!document.body) {
      return null;
    }
    const labelled = LABELLED_AMOUNT.exec(visibleTextOutsideOffLimits(document.body));
    return labelled ? { node: document.body, balance: labelled[1], status: "", expiry: "" } : null;
  }

  function readError() {
    for (let i = 0; i < selectors.errors.length; i++) {
      const candidates = document.querySelectorAll(selectors.errors[i]);
      for (let j = 0; j < candidates.length; j++) {
        const text = shownText(candidates[j]);
        if (text) {
          return text.replace(/\d{6,}/g, "…");
        }
      }
    }
    return null;
  }

  function signature(result) {
    return [result.balance, result.status, result.expiry].join("\u0000");
  }

  function isFresh(result) {
    return !baseline || result.node !== baseline.node || signature(result) !== signature(baseline);
  }

  function resultMessage(result, trigger) {
    return {
      type: "result_detected",
      balance: result.balance,
      status: result.status || null,
      expiry: result.expiry || null,
      trigger: trigger,
    };
  }

  function reportReadiness() {
    if (locateFields().missing.length === 0) {
      if (!readyReported) {
        readyReported = true;
        post({ type: "ready" });
      }
    } else {
      readyReported = false;
    }
  }

  function scan() {
    scanTimer = null;
    if (location.href !== lastHref) {
      lastHref = location.href;
      readyReported = false;
    }
    reportReadiness();
    if (!armed) {
      return;
    }
    const result = readStructuredResult();
    if (result && isFresh(result)) {
      armed = false;
      baseline = result;
      lastError = null;
      post(resultMessage(result, "mutation"));
      return;
    }
    const error = readError();
    if (error && error !== lastError) {
      lastError = error;
      post({ type: "error_detected", text: error });
    }
  }

  function scheduleScan() {
    if (scanTimer === null) {
      scanTimer = setTimeout(scan, SCAN_DELAY_MS);
    }
  }

  function fill(parts, pin) {
    const fields = locateFields();
    if (fields.missing.length > 0) {
      post({ type: "missing_fields", selectors: fields.missing });
      return;
    }
    if (parts.length !== fields.numbers.length) {
      throw new Error("fill command does not match configured number fields");
    }
    fields.numbers.forEach(function (input, index) {
      setNativeValue(input, parts[index]);
    });
    let fieldCount = fields.numbers.length;
    if (fields.pin && typeof pin === "string") {
      setNativeValue(fields.pin, pin);
      fieldCount++;
    }
    fields.numbers[0].scrollIntoView({ block: "center" });
    armed = false;
    lastError = null;
    baseline = readStructuredResult();
    post({ type: "filled", fieldCount: fieldCount });
  }

  function grabResult() {
    const result = readStructuredResult() || readTextFallback();
    if (!result) {
      post({ type: "no_result" });
      return;
    }
    armed = false;
    baseline = result;
    post(resultMessage(result, "manual"));
  }

  function onUserAction(event) {
    const target = event.target;
    if (!(target instanceof Element) || isOffLimits(target)) {
      return;
    }
    if (event.type === "submit" || target.closest(SUBMIT_LIKE)) {
      armed = true;
      lastError = null;
      scheduleScan();
    }
  }

  function isOffLimitsMutation(record) {
    const target = record.target.nodeType === Node.ELEMENT_NODE ? record.target : record.target.parentElement;
    return target !== null && isOffLimits(target);
  }

  bridge.onmessage = function (event) {
    const command = JSON.parse(event.data);
    if (command.type === "fill") {
      fill(command.parts, command.pin);
    } else if (command.type === "grab_result") {
      grabResult();
    } else {
      throw new Error("unknown bridge command");
    }
  };
  window.__voucherCheckGrabResult = grabResult;

  document.addEventListener("click", onUserAction, { capture: true, passive: true });
  document.addEventListener("submit", onUserAction, { capture: true, passive: true });
  window.addEventListener("hashchange", scheduleScan);
  window.addEventListener("popstate", scheduleScan);
  new MutationObserver(function (records) {
    if (!records.every(isOffLimitsMutation)) {
      scheduleScan();
    }
  }).observe(document, { childList: true, subtree: true, attributes: true, characterData: true });

  setTimeout(function () {
    reportReadiness();
    if (!readyReported) {
      post({ type: "missing_fields", selectors: locateFields().missing });
    }
  }, CONFIG.waitTimeoutMs);
  scheduleScan();
})();
