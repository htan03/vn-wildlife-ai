(() => {
  'use strict';
  const $ = (selector, root = document) => root.querySelector(selector);
  const $$ = (selector, root = document) => [...root.querySelectorAll(selector)];
  let toastTimer;
  function toast(message) {
    const el = $('[data-toast]');
    if (!el) return;
    clearTimeout(toastTimer);
    el.textContent = message;
    el.hidden = false;
    toastTimer = setTimeout(() => { el.hidden = true; }, 4200);
  }
  window.VNWildlifeUI = { toast };

  const toggle = $('[data-password-toggle]');
  toggle?.addEventListener('click', () => {
    const input = document.getElementById(toggle.getAttribute('aria-controls'));
    const show = input.type === 'password';
    input.type = show ? 'text' : 'password';
    toggle.setAttribute('aria-pressed', String(show));
    toggle.setAttribute('aria-label', show ? 'Ẩn mật khẩu' : 'Hiện mật khẩu');
  });

  const form = $('[data-login-form]');
  window.addEventListener('pageshow', () => {
    const submit = form?.querySelector('button[type="submit"]');
    if (submit) {
      submit.disabled = false;
      submit.removeAttribute('aria-busy');
      $('span', submit).textContent = 'Đăng nhập';
    }
  });
  form?.addEventListener('submit', () => {
    if (document.body.dataset.preview === 'true') return;
    const submit = $('button[type="submit"]', form);
    if (submit && form.checkValidity()) {
      submit.disabled = true;
      submit.setAttribute('aria-busy', 'true');
      $('span', submit).textContent = 'Đang đăng nhập…';
    }
  });

  const sidebar = $('#adminSidebar');
  const opener = $('[data-menu-open]');
  const backdrop = $('.sidebar-backdrop');
  const main = $('#pageMain');
  function closeMenu() {
    if (!sidebar || !opener || !backdrop) return;
    sidebar.classList.remove('is-open');
    opener.setAttribute('aria-expanded', 'false');
    backdrop.hidden = true;
    document.body.style.overflow = '';
    if (main) main.inert = false;
  }
  opener?.addEventListener('click', () => {
    sidebar.classList.add('is-open');
    opener.setAttribute('aria-expanded', 'true');
    backdrop.hidden = false;
    document.body.style.overflow = 'hidden';
    if (main) main.inert = true;
    $('[data-menu-close]', sidebar)?.focus();
  });
  $$('[data-menu-close]').forEach(el => el.addEventListener('click', () => {
    closeMenu();
    opener?.focus();
  }));
  $$('.main-nav a[aria-current="page"], .submission-tabs a[aria-current="page"]').forEach(link => link.addEventListener('click', event => {
    if (event.button !== 0 || event.ctrlKey || event.metaKey || event.shiftKey || event.altKey) return;
    const target = new URL(link.href);
    const current = new URL(window.location.href);
    const sameDefaultTab = link.closest('.submission-tabs') && target.pathname === current.pathname
      && target.search === '?status=PENDING_REVIEW' && !current.search && !current.hash;
    if (target.href !== current.href && !sameDefaultTab) return;

    event.preventDefault();
    if (sidebar?.classList.contains('is-open')) {
      closeMenu();
      opener?.focus();
    }
  }));
  document.addEventListener('keydown', event => {
    if (event.key === 'Escape' && sidebar?.classList.contains('is-open')) {
      closeMenu();
      opener?.focus();
    }
    if (event.key === 'Tab' && sidebar?.classList.contains('is-open')) {
      const focusable = $$('a:not([aria-disabled="true"]), button:not([disabled])', sidebar);
      if (event.shiftKey && document.activeElement === focusable[0]) {
        focusable.at(-1)?.focus(); event.preventDefault();
      } else if (!event.shiftKey && document.activeElement === focusable.at(-1)) {
        focusable[0]?.focus(); event.preventDefault();
      }
    }
  });
  window.addEventListener('resize', () => { if (window.innerWidth > 920) closeMenu(); });
  $$('[aria-disabled="true"][data-unavailable]').forEach(el => {
    el.addEventListener('click', event => {
      event.preventDefault();
      toast('Mục “' + el.dataset.unavailable + '” chưa sẵn sàng.');
    });
  });

  $$('[data-live-date]').forEach(el => {
    el.textContent = new Intl.DateTimeFormat('vi-VN', { day:'2-digit', month:'2-digit', year:'numeric' }).format(new Date());
  });
  $$('.observation-thumb img').forEach(img => {
    img.addEventListener('error', () => { img.hidden = true; });
  });

  const search = $('[data-table-search]');
  let currentFilter = 'all';
  const normalize = str => str.normalize('NFD').replace(/[\u0300-\u036f]/g, '').replace(/đ/g, 'd').replace(/Đ/g, 'D').toLowerCase();
  function filterRows() {
    const rows = $$('[data-submission-row]');
    const term = normalize(search?.value.trim() || '');
    let count = 0;
    rows.forEach(row => {
      const matchesTerm = normalize(row.dataset.search || row.textContent).includes(term);
      const matchesFilter = currentFilter === 'all' || row.dataset.attention === 'true';
      row.hidden = !(matchesTerm && matchesFilter);
      if (!row.hidden) count++;
    });
    const empty = $('[data-empty-search]');
    if (empty) empty.hidden = count !== 0 || rows.length === 0;
    const label = $('[data-visible-count]');
    if (label && rows.length) label.textContent = 'Hiển thị ' + count + ' / ' + rows.length + ' ghi nhận';
  }
  search?.addEventListener('input', filterRows);
  $$('[data-filter]').forEach(button => button.addEventListener('click', () => {
    currentFilter = button.dataset.filter;
    $$('[data-filter]').forEach(tab => {
      const active = tab === button;
      tab.classList.toggle('is-active', active);
      tab.setAttribute('aria-pressed', String(active));
    });
    filterRows();
  }));
  if (!$$('[data-submission-row]').length) {
    if (search) search.disabled = true;
    $$('[data-filter]').forEach(button => { button.disabled = true; });
  }
  filterRows();
})();
