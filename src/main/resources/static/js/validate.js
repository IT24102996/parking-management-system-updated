/* Lightweight, safe form validation
 * - Activates ONLY on forms with [data-validate]
 * - Uses native HTML rules (required, min, max, pattern, type)
 * - Adds a simple 0–100 validator when you put data-percent on an input
 * - Shows errors in a sibling .field-error (creates one if missing)
 * - Sets aria-invalid="true" and .is-invalid (Bootstrap-friendly)
 * - Exposes window.Validate.validateForm(form) for manual checks if needed
 */
(function () {
  'use strict';

  // ---------- small utils ----------
  const $$ = (sel, root = document) => Array.from(root.querySelectorAll(sel));
  const byId = (id) => document.getElementById(id);

  function ensureErrorNode(field) {
    // Use an existing sibling .field-error or create a small element after input
    const next = field.nextElementSibling;
    if (next && next.classList && next.classList.contains('field-error')) return next;

    const small = document.createElement('small');
    small.className = 'field-error';
    field.insertAdjacentElement('afterend', small);
    return small;
  }

  function isEmpty(val) {
    return val == null || String(val).trim() === '';
  }

  function asNumber(val) {
    const n = Number(val);
    return Number.isFinite(n) ? n : NaN;
  }

  function typeOf(field) {
    const t = (field.getAttribute('type') || '').toLowerCase();
    if (t) return t;
    if (field.tagName === 'TEXTAREA') return 'text';
    return 'text';
  }

  function inRangeNumber(n, minAttr, maxAttr) {
    let ok = true;
    if (minAttr !== null && minAttr !== '' && !Number.isNaN(Number(minAttr))) {
      ok = ok && n >= Number(minAttr);
    }
    if (maxAttr !== null && maxAttr !== '' && !Number.isNaN(Number(maxAttr))) {
      ok = ok && n <= Number(maxAttr);
    }
    return ok;
  }

  // For date-like inputs, rely on string comparison if values are ISO-like (yyyy-mm-dd etc.)
  function inRangeDateLike(val, minAttr, maxAttr) {
    let ok = true;
    if (minAttr) ok = ok && (val >= minAttr);
    if (maxAttr) ok = ok && (val <= maxAttr);
    return ok;
  }

  // ---------- core validation ----------
  function getFieldError(field) {
    // Skip disabled or non-validatable
    if (field.disabled) return null;

    const tag = field.tagName;
    const t = typeOf(field);
    const val = field.value;

    // Required
    const required = field.hasAttribute('required') || field.getAttribute('aria-required') === 'true';
    if (required) {
      // Check checkboxes/radios differently
      if (t === 'checkbox' || t === 'radio') {
        const name = field.getAttribute('name');
        if (name) {
          const group = $$(`input[type="${t}"][name="${CSS.escape(name)}"]`, field.form || document)
            .filter(el => !el.disabled);
          const anyChecked = group.some(el => el.checked);
          if (!anyChecked) {
            return field.getAttribute('data-msg-required') || 'This field is required.';
          }
        } else if (!field.checked) {
          return field.getAttribute('data-msg-required') || 'This field is required.';
        }
      } else if (isEmpty(val)) {
        return field.getAttribute('data-msg-required') || 'This field is required.';
      }
    }

    // data-percent (0..100)
    if (field.hasAttribute('data-percent') && !isEmpty(val)) {
      const n = asNumber(val);
      if (Number.isNaN(n) || n < 0 || n > 100) {
        return field.getAttribute('data-msg-percent') || 'Enter a value between 0 and 100.';
      }
    }

    // Pattern (prefer data-pattern over native pattern so we never throw)
    const rx = field.getAttribute('data-pattern') || field.getAttribute('pattern');
    if (rx && !isEmpty(val)) {
      let re;
      try { re = new RegExp(rx); } catch (e) { /* ignore bad patterns */ }
      if (re && !re.test(val)) {
        return field.getAttribute('data-msg-pattern') || 'Value does not match the required format.';
      }
    }

    // Min / Max (numbers & date-like)
    const minAttr = field.getAttribute('min');
    const maxAttr = field.getAttribute('max');
    if ((minAttr !== null || maxAttr !== null) && !isEmpty(val)) {
      if (t === 'number' || t === 'range') {
        const n = asNumber(val);
        if (Number.isNaN(n) || !inRangeNumber(n, minAttr, maxAttr)) {
          // Choose best message
          if (minAttr !== null && maxAttr !== null) {
            return field.getAttribute('data-msg-range') ||
              `Enter a value between ${minAttr} and ${maxAttr}.`;
          }
          if (minAttr !== null) {
            return field.getAttribute('data-msg-min') ||
              `Enter a value greater than or equal to ${minAttr}.`;
          }
          return field.getAttribute('data-msg-max') ||
            `Enter a value less than or equal to ${maxAttr}.`;
        }
      } else if (t === 'date' || t === 'datetime-local' || t === 'month' || t === 'time' || t === 'week') {
        if (!inRangeDateLike(val, minAttr, maxAttr)) {
          if (minAttr && maxAttr) {
            return field.getAttribute('data-msg-range') ||
              `Pick a value between ${minAttr} and ${maxAttr}.`;
          }
          if (minAttr) {
            return field.getAttribute('data-msg-min') ||
              `Pick a value on or after ${minAttr}.`;
          }
          return field.getAttribute('data-msg-max') ||
            `Pick a value on or before ${maxAttr}.`;
        }
      }
    }

    // Native type checks (email/url) — keep it simple
    if (!isEmpty(val)) {
      if (t === 'email') {
        const simpleEmail = /^[^\s@]+@[^\s@]+\.[^\s@]+$/;
        if (!simpleEmail.test(val)) {
          return field.getAttribute('data-msg-email') || 'Enter a valid email address.';
        }
      } else if (t === 'url') {
        try { new URL(val); } catch {
          return field.getAttribute('data-msg-url') || 'Enter a valid URL.';
        }
      }
    }

    // OK
    return null;
  }

  function showFieldState(field, errorMsg) {
    const node = ensureErrorNode(field);
    if (errorMsg) {
      node.textContent = errorMsg;
      node.hidden = false;
      field.setAttribute('aria-invalid', 'true');
      field.classList.add('is-invalid');
    } else {
      node.textContent = '';
      node.hidden = true;
      field.removeAttribute('aria-invalid');
      field.classList.remove('is-invalid');
    }
  }

  function validateField(field) {
    const err = getFieldError(field);
    showFieldState(field, err);
    return !err;
  }

  function validateForm(form) {
    const fields = $$('input, select, textarea', form)
      .filter(el => !el.readOnly && !el.closest('[hidden]'));
    let firstInvalid = null;
    let ok = true;
    for (const f of fields) {
      const good = validateField(f);
      if (!good) {
        ok = false;
        if (!firstInvalid) firstInvalid = f;
      }
    }
    if (!ok && firstInvalid && typeof firstInvalid.focus === 'function') {
      firstInvalid.focus({ preventScroll: false });
    }
    return ok;
  }

  // ---------- wiring ----------
  function bindForm(form) {
    // Do not interfere with native bubble messages
    form.setAttribute('novalidate', 'novalidate');

    // Live feedback
    $$('input, select, textarea', form).forEach((field) => {
      field.addEventListener('blur', () => validateField(field));
      field.addEventListener('input', () => {
        // Clear error as user types if valid now
        if (field.getAttribute('aria-invalid') === 'true') validateField(field);
      });
      // If the element already has value on load, validate once
      if (!isEmpty(field.value)) validateField(field);
    });

    // On submit
    form.addEventListener('submit', (e) => {
      const ok = validateForm(form);
      if (!ok) e.preventDefault();
    });
  }

  function init() {
    // Only forms explicitly marked with data-validate
    const forms = $$('form[data-validate]');
    forms.forEach(bindForm);
  }

  if (document.readyState === 'loading') {
    document.addEventListener('DOMContentLoaded', init, { once: true });
  } else {
    init();
  }

  // Public API (opt-in use from inline handlers if you want)
  window.Validate = Object.freeze({
    validateField,
    validateForm
  });
})();
