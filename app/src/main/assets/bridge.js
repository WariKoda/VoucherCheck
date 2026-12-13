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
  // Server-rendered forms are often hydrated after the fill: the framework then clears the inputs or swaps
  // the nodes. These passes (ms after the fill) put the values back unless the user has typed meanwhile.
  const HYDRATION_RECHECK_MS = [350, 900, 1800, 3200];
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
  let hydrationWatch = null;
  let hydrationTimers = [];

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
    const wanted = fieldSelectors();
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

  function fieldSelectors() {
    return selectors.pinField ? selectors.numberFields.concat(selectors.pinField) : selectors.numberFields;
  }

  function setNativeValue(input, value) {
    input.dispatchEvent(new FocusEvent("focus", { bubbles: false }));
    input.dispatchEvent(new FocusEvent("focusin", { bubbles: true }));
    const setter = Object.getOwnPropertyDescriptor(HTMLInputElement.prototype, "value").set;
    setter.call(input, value);
    input.dispatchEvent(new Event("input", { bubbles: true }));
    input.dispatchEvent(new Event("change", { bubbles: true }));
    input.dispatchEvent(new FocusEvent("blur", { bubbles: false }));
    input.dispatchEvent(new FocusEvent("focusout", { bubbles: true }));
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

  function cancelHydrationWatch() {
    hydrationTimers.forEach(clearTimeout);
    hydrationTimers = [];
    // Drops the card values from page memory as soon as the watch ends.
    hydrationWatch = null;
  }

  function hydrationCheck(pass) {
    const watch = hydrationWatch;
    if (!watch) {
      return;
    }
    // Querying again each pass covers nodes that were detached and replaced since the fill.
    const fields = locateFields();
    if (fields.missing.length === 0) {
      fields.numbers.forEach(function (input, index) {
        if (input.value !== watch.parts[index]) {
          setNativeValue(input, watch.parts[index]);
        }
      });
      if (fields.pin && typeof watch.pin === "string" && fields.pin.value !== watch.pin) {
        setNativeValue(fields.pin, watch.pin);
      }
    }
    if (pass === HYDRATION_RECHECK_MS.length - 1) {
      cancelHydrationWatch();
    }
  }

  function startHydrationWatch(parts, pin) {
    cancelHydrationWatch();
    hydrationWatch = { parts: parts.slice(), pin: pin };
    HYDRATION_RECHECK_MS.forEach(function (delay, pass) {
      hydrationTimers.push(setTimeout(hydrationCheck, delay, pass));
    });
  }

  // Only trusted events count: the page's own scripts and this bridge dispatch synthetic ones.
  function onFieldEdit(event) {
    if (!hydrationWatch || !event.isTrusted) {
      return;
    }
    const target = event.target;
    if (target instanceof Element && !isOffLimits(target) && fieldSelectors().some(function (selector) { return target.matches(selector); })) {
      cancelHydrationWatch();
    }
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
    if (document.readyState === "loading") {
      return;
    }
    if (locateFields().missing.length === 0) {
      if (!readyReported) {
        readyReported = true;
        post({ type: "ready" });
      }
    } else {
      readyReported = false;
    }
  }

  function onWindowLoad() {
    scheduleScan();
    // Async scripts (such as form focus listeners) can attach between DOMContentLoaded and load.
    if (!hydrationWatch) {
      return;
    }
    const fields = locateFields();
    if (fields.numbers.length > 0) {
      fields.numbers[0].dispatchEvent(new FocusEvent("focusin", { bubbles: true }));
      fields.numbers[0].dispatchEvent(new FocusEvent("focusout", { bubbles: true }));
    }
  }

  // Once the user has submitted and the old result is gone from the page, the next result may legitimately
  // show the same figures. A loading indicator alone is no signal: it can coexist with the stale result,
  // which must not be reported as new.
  function forgetBaselineWhenResultIsGone() {
    if (armed && baseline && readStructuredResult() === null) {
      baseline = null;
    }
  }

  function scan() {
    scanTimer = null;
    if (location.href !== lastHref) {
      lastHref = location.href;
      readyReported = false;
      cancelHydrationWatch();
    }
    reportReadiness();
    if (!armed) {
      return;
    }
    forgetBaselineWhenResultIsGone();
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
    startHydrationWatch(parts, pin);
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
  document.addEventListener("DOMContentLoaded", scheduleScan, { once: true });
  window.addEventListener("load", onWindowLoad, { once: true });
  window.addEventListener("hashchange", scheduleScan);
  window.addEventListener("popstate", scheduleScan);
  ["input", "change", "keydown"].forEach(function (type) {
    document.addEventListener(type, onFieldEdit, { capture: true, passive: true });
  });
  window.addEventListener("pagehide", cancelHydrationWatch);
  new MutationObserver(function (records) {
    if (!records.every(isOffLimitsMutation)) {
      // The debounced scan can miss a result that vanishes and returns within one delay.
      forgetBaselineWhenResultIsGone();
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
