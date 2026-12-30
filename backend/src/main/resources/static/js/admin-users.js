(() => {
  'use strict';
  const $ = (selector, root = document) => root.querySelector(selector);
  const $$ = (selector, root = document) => [...root.querySelectorAll(selector)];
  if (!document.body.classList.contains('users-page')) return;

  const apiBase = document.body.dataset.usersApi;
  const defaultAvatar = document.body.dataset.defaultAvatar;
  const currentUserId = document.body.dataset.currentUserId;
  const filters = $('[data-user-filters]');
  const form = $('[data-user-form]');
  const editor = $('#userEditor');
  const details = $('#userDetails');
  const confirmation = $('#userStatusConfirm');
  const state = { page: 0, data: null, loading: false, mutating: false, expired: false,
    editorId: null, detailUser: null, statusUser: null, detailRequest: 0, listRequest: 0 };
  const roleLabel = role => role === 'ADMIN' ? 'Quản trị viên' : 'Người dùng';
  const statusLabel = status => status === 'BLOCKED' ? 'Đã khóa' : 'Đang hoạt động';
  const dateLabel = value => {
    if (!value) return '—';
    const date = new Date(value);
    return Number.isNaN(date.getTime()) ? '—' : new Intl.DateTimeFormat('vi-VN', {
      dateStyle: 'short', timeStyle: 'short'
    }).format(date);
  };

  function notify(message) {
    window.VNWildlifeUI?.toast(message);
  }

  function showError(message) {
    $('[data-users-error-text]').textContent = message;
    $('[data-users-error]').hidden = false;
    $('[data-login-again]').hidden = !state.expired;
    $('[data-load-retry]').hidden = state.expired;
  }

  function updateControls() {
    const busy = state.loading || state.mutating || state.expired;
    $$('input, select, button', filters).forEach(element => { element.disabled = busy; });
    $('[data-page-size]').disabled = busy;
    $('[data-create-user]').disabled = state.mutating || state.expired;
    $('[data-previous-page]').disabled = busy || !state.data || state.data.first;
    $('[data-next-page]').disabled = busy || !state.data || state.data.last;
    $$('[data-user-action]').forEach(button => {
      button.disabled = busy || button.dataset.selfLock === 'true';
    });
    $('[data-save-user]').disabled = state.mutating || state.expired;
    $('[data-confirm-status]').disabled = state.mutating || state.expired;
  }

  async function request(path = '', options = {}) {
    const headers = { Accept: 'application/json', ...options.headers };
    if (options.method && options.method !== 'GET') {
      const csrfToken = $('meta[name="_csrf"]')?.content;
      const csrfHeader = $('meta[name="_csrf_header"]')?.content;
      if (!csrfToken || !csrfHeader) throw new Error('Không tìm thấy thông tin bảo mật. Vui lòng tải lại trang.');
      headers[csrfHeader] = csrfToken;
    }
    if (options.body) headers['Content-Type'] = 'application/json';
    let response;
    try {
      response = await fetch(apiBase + path, { ...options, headers, credentials: 'same-origin' });
    } catch {
      throw new Error('Không kết nối được máy chủ. Vui lòng kiểm tra kết nối và thử lại.');
    }
    if (response.status === 401) {
      state.expired = true;
      showError('Phiên đăng nhập đã hết hạn hoặc tài khoản đã bị khóa. Vui lòng đăng nhập lại.');
      updateControls();
      throw new Error('Phiên đăng nhập không còn hợp lệ. Vui lòng đăng nhập lại.');
    }
    if (response.status === 403) {
      throw new Error('Không đủ quyền hoặc phiên bảo mật đã thay đổi. Vui lòng tải lại trang.');
    }
    let data;
    try {
      data = await response.json();
    } catch {
      throw new Error('Không đọc được phản hồi từ máy chủ. Vui lòng tải lại trang.');
    }
    if (!response.ok) {
      const message = data.detail || 'Không thực hiện được thao tác. Vui lòng thử lại.';
      throw new Error(Array.isArray(data.errors) ? message + '\n' + data.errors.join('\n') : message);
    }
    return data;
  }

  function appendCell(row, text, className = '') {
    const cell = document.createElement('td');
    cell.textContent = text ?? '—';
    if (className) cell.className = className;
    row.append(cell);
    return cell;
  }

  function actionButton(user, action, label) {
    const button = document.createElement('button');
    button.type = 'button';
    button.className = 'users-action' + (action === 'block' ? ' users-action-lock' : '');
    button.textContent = label;
    button.dataset.userId = user.id;
    button.dataset.userAction = action;
    if (action === 'block' && user.id === currentUserId) {
      button.dataset.selfLock = 'true';
      button.title = 'Bạn không thể tự khóa tài khoản đang đăng nhập';
      button.setAttribute('aria-label', 'Khóa tài khoản — không thể tự khóa tài khoản đang đăng nhập');
      button.disabled = true;
    }
    return button;
  }

  function setAvatar(image, user) {
    image.onerror = null;
    if (!user.avatarUrl) {
      image.src = defaultAvatar;
      return;
    }
    // Dùng URL cùng máy chủ và ảnh mặc định nếu file không còn đọc được.
    image.onerror = () => {
      image.onerror = null;
      image.src = defaultAvatar;
    };
    image.src = `${apiBase}/${encodeURIComponent(user.id)}/avatar`;
  }

  function renderRows(users) {
    const body = $('[data-users-body]');
    body.replaceChildren();
    if (!users.length) {
      const row = document.createElement('tr');
      const cell = appendCell(row, 'Không tìm thấy người dùng phù hợp.', 'users-empty');
      cell.colSpan = 6;
      body.append(row);
      return;
    }
    users.forEach(user => {
      const row = document.createElement('tr');
      const nameCell = appendCell(row, '');
      const identity = document.createElement('div');
      identity.className = 'users-identity';
      const avatar = document.createElement('img');
      avatar.className = 'users-avatar';
      avatar.alt = '';
      avatar.loading = 'lazy';
      setAvatar(avatar, user);
      const nameBlock = document.createElement('div');
      const name = document.createElement('strong');
      name.className = 'users-name list-ellipsis';
      // Dùng textContent cho dữ liệu từ API để tên/email không được diễn giải thành HTML.
      name.textContent = user.displayName;
      name.title = name.textContent;
      nameBlock.append(name);
      if (user.id === currentUserId) {
        const hint = document.createElement('small');
        hint.className = 'users-self-label';
        hint.textContent = 'Tài khoản của bạn';
        nameBlock.append(hint);
      }
      identity.append(avatar, nameBlock);
      nameCell.append(identity);
      const emailCell = appendCell(row, '', 'users-email');
      const email = document.createElement('span');
      email.className = 'users-email-text list-ellipsis';
      email.textContent = user.email ?? '—';
      email.title = email.textContent;
      emailCell.append(email);
      appendCell(row, roleLabel(user.role));
      const statusCell = appendCell(row, '');
      const badge = document.createElement('span');
      badge.className = 'users-state' + (user.status === 'BLOCKED' ? ' users-state-blocked' : '');
      badge.textContent = statusLabel(user.status);
      statusCell.append(badge);
      appendCell(row, dateLabel(user.createdAt));
      const actions = document.createElement('div');
      actions.className = 'users-actions';
      actions.append(actionButton(user, 'view', 'Xem'), actionButton(user, 'edit', 'Sửa'),
        actionButton(user, user.status === 'BLOCKED' ? 'unblock' : 'block',
          user.status === 'BLOCKED' ? 'Mở khóa tài khoản' : 'Khóa tài khoản'));
      appendCell(row, '').append(actions);
      body.append(row);
    });
  }

  async function loadUsers() {
    if (state.expired) return;
    const requestId = ++state.listRequest;
    state.loading = true;
    $('[data-users-error]').hidden = true;
    $('[data-users-loading]').hidden = false;
    $('[data-users-table]').setAttribute('aria-busy', 'true');
    updateControls();
    const query = new URLSearchParams({ page: String(state.page), size: $('[data-page-size]').value });
    // Đọc trực tiếp giá trị vì các ô lọc tạm bị disabled trong lúc tải/lưu.
    for (const key of ['keyword', 'role', 'status']) {
      const value = filters.elements[key].value.trim();
      if (value) query.set(key, value);
    }
    try {
      const data = await request('?' + query);
      if (requestId !== state.listRequest) return;
      if (!Array.isArray(data.content) || !Number.isInteger(data.totalPages)) {
        throw new Error('Dữ liệu danh sách không hợp lệ. Vui lòng thử lại.');
      }
      if (state.page > 0 && state.page >= data.totalPages) {
        state.page = Math.max(0, data.totalPages - 1);
        await loadUsers();
        return;
      }
      state.data = data;
      renderRows(data.content);
      $('[data-users-total]').textContent = data.totalElements + ' người dùng';
      const start = data.totalElements ? data.number * data.size + 1 : 0;
      const end = data.totalElements ? start + data.content.length - 1 : 0;
      $('[data-users-summary]').textContent = `Hiển thị ${start}–${end} / ${data.totalElements} người dùng`;
      $('[data-page-label]').textContent = `Trang ${data.totalPages ? data.number + 1 : 0} / ${data.totalPages}`;
    } catch (error) {
      if (requestId !== state.listRequest) return;
      if (!state.expired) showError(error.message || 'Không tải được danh sách. Vui lòng kiểm tra kết nối.');
      if (!state.data) {
        $('[data-users-total]').textContent = 'Chưa tải được';
        $('[data-users-summary]').textContent = 'Chưa tải được danh sách người dùng';
      }
    } finally {
      if (requestId === state.listRequest) {
        state.loading = false;
        $('[data-users-loading]').hidden = true;
        $('[data-users-table]').setAttribute('aria-busy', 'false');
        updateControls();
      }
    }
  }

  function openEditor(user = null) {
    state.editorId = user?.id || null;
    form.reset();
    $('[data-editor-error]').hidden = true;
    $('#userEditorTitle').textContent = user ? 'Sửa thông tin người dùng' : 'Thêm người dùng';
    $('[data-save-user]').textContent = user ? 'Lưu thay đổi' : 'Thêm người dùng';
    $('[data-editor-description]').textContent = user
      ? 'Cập nhật tên hiển thị và email của tài khoản.'
      : 'Tài khoản mới có vai trò Người dùng và trạng thái Đang hoạt động.';
    form.elements.displayName.value = user?.displayName || '';
    form.elements.email.value = user?.email || '';
    form.elements.password.required = !user;
    form.elements.password.disabled = Boolean(user);
    $('[data-password-field]').hidden = Boolean(user);
    editor.showModal();
    form.elements.displayName.focus();
  }

  async function openUser(id, mode, button) {
    const requestId = ++state.detailRequest;
    button.disabled = true;
    button.setAttribute('aria-busy', 'true');
    try {
      const user = await request('/' + encodeURIComponent(id));
      if (requestId !== state.detailRequest || state.expired) return;
      if (mode === 'edit') {
        openEditor(user);
      } else if (mode === 'view') {
        state.detailUser = user;
        setAvatar($('[data-detail-avatar]', details), user);
        const values = { ...user, role: roleLabel(user.role), status: statusLabel(user.status),
          createdAt: dateLabel(user.createdAt) };
        $$('[data-detail]', details).forEach(element => { element.textContent = values[element.dataset.detail] ?? '—'; });
        details.showModal();
      } else {
        if (user.id === currentUserId && user.status === 'ACTIVE') {
          throw new Error('Không thể tự khóa tài khoản đang đăng nhập.');
        }
        state.statusUser = user;
        const blocking = user.status === 'ACTIVE';
        const label = blocking ? 'Khóa tài khoản' : 'Mở khóa tài khoản';
        $('#userStatusTitle').textContent = label;
        $('[data-confirm-status]').textContent = label;
        $('[data-confirm-status]').classList.toggle('users-lock-button', blocking);
        $('[data-confirm-status]').classList.toggle('button-primary', !blocking);
        $('#userStatusDescription').textContent = blocking
          ? `Khóa tài khoản ${user.displayName} (${user.email})? Tài khoản sẽ không thể đăng nhập hoặc tiếp tục sử dụng phiên hiện tại.`
          : `Mở khóa tài khoản ${user.displayName} (${user.email})? Người dùng có thể đăng nhập lại sau khi mở khóa.`;
        $('[data-status-error]').hidden = true;
        confirmation.showModal();
      }
    } catch (error) {
      if (requestId === state.detailRequest) {
        if (!state.expired) showError(error.message || 'Không tải được thông tin người dùng.');
      }
    } finally {
      button.removeAttribute('aria-busy');
      button.disabled = state.expired || state.mutating || button.dataset.selfLock === 'true';
      updateControls();
    }
  }

  function setDialogBusy(dialog, busy) {
    dialog.setAttribute('aria-busy', String(busy));
    $$('button, input', dialog).forEach(element => { element.disabled = busy; });
    // Trường mật khẩu luôn bị vô hiệu hóa khi sửa, kể cả sau khi lưu thất bại.
    if (dialog === editor && state.editorId) form.elements.password.disabled = true;
  }

  filters.addEventListener('submit', event => {
    event.preventDefault();
    state.page = 0;
    loadUsers();
  });
  filters.addEventListener('reset', () => {
    // Chờ trình duyệt hoàn tất reset trước khi đọc lại các trường lọc.
    queueMicrotask(() => { state.page = 0; loadUsers(); });
  });
  $('[data-page-size]').addEventListener('change', () => { state.page = 0; loadUsers(); });
  $('[data-previous-page]').addEventListener('click', () => { if (state.page > 0) { state.page--; loadUsers(); } });
  $('[data-next-page]').addEventListener('click', () => { if (state.data && !state.data.last) { state.page++; loadUsers(); } });
  $('[data-load-retry]').addEventListener('click', loadUsers);
  $('[data-create-user]').addEventListener('click', () => {
    state.detailRequest++;
    if (!state.expired) openEditor();
  });
  $('[data-users-body]').addEventListener('click', event => {
    const button = event.target.closest('[data-user-action]');
    if (button && !button.disabled) openUser(button.dataset.userId, button.dataset.userAction, button);
  });
  $('[data-edit-from-details]').addEventListener('click', event => {
    const id = state.detailUser.id;
    details.close();
    openUser(id, 'edit', event.currentTarget);
  });
  $$('[data-close-dialog]').forEach(button => button.addEventListener('click', () => button.closest('dialog').close()));
  $$('dialog.users-dialog').forEach(dialog => dialog.addEventListener('cancel', event => {
    if (dialog.getAttribute('aria-busy') === 'true') event.preventDefault();
  }));
  editor.addEventListener('close', () => {
    form.reset();
    form.elements.password.value = '';
    state.editorId = null;
  });

  form.addEventListener('submit', async event => {
    event.preventDefault();
    if (state.mutating || state.expired || !form.reportValidity()) return;
    const errorBox = $('[data-editor-error]');
    const payload = { displayName: form.elements.displayName.value.trim(), email: form.elements.email.value.trim() };
    if (!payload.displayName) {
      errorBox.textContent = 'Tên hiển thị không được để trống.';
      errorBox.hidden = false;
      return;
    }
    if (!state.editorId) {
      payload.password = form.elements.password.value;
      if (new TextEncoder().encode(payload.password).length > 72) {
        errorBox.textContent = 'Mật khẩu không được vượt quá 72 byte UTF-8.';
        errorBox.hidden = false;
        return;
      }
    }
    const editing = Boolean(state.editorId);
    const path = editing ? '/' + encodeURIComponent(state.editorId) : '';
    state.mutating = true;
    errorBox.hidden = true;
    setDialogBusy(editor, true);
    updateControls();
    try {
      const saved = await request(path, { method: editing ? 'PUT' : 'POST', body: JSON.stringify(payload) });
      editor.close();
      if (saved.id === currentUserId) $('[data-user-email]').textContent = saved.email;
      notify(editing ? 'Đã cập nhật thông tin người dùng.' : 'Đã thêm người dùng.');
      if (!editing) state.page = 0;
      await loadUsers();
    } catch (error) {
      errorBox.textContent = error.message || 'Không lưu được người dùng. Vui lòng kiểm tra kết nối.';
      errorBox.hidden = false;
    } finally {
      state.mutating = false;
      setDialogBusy(editor, false);
      updateControls();
    }
  });

  $('[data-confirm-status]').addEventListener('click', async () => {
    if (state.mutating || state.expired || !state.statusUser) return;
    const blocking = state.statusUser.status === 'ACTIVE';
    const errorBox = $('[data-status-error]');
    state.mutating = true;
    errorBox.hidden = true;
    setDialogBusy(confirmation, true);
    updateControls();
    try {
      await request('/' + encodeURIComponent(state.statusUser.id) + (blocking ? '/block' : '/unblock'), { method: 'PATCH' });
      confirmation.close();
      notify(blocking ? 'Đã khóa tài khoản.' : 'Đã mở khóa tài khoản.');
      await loadUsers();
    } catch (error) {
      errorBox.textContent = error.message || 'Không cập nhật được trạng thái. Vui lòng kiểm tra kết nối.';
      errorBox.hidden = false;
    } finally {
      state.mutating = false;
      setDialogBusy(confirmation, false);
      updateControls();
    }
  });

  loadUsers();
})();
