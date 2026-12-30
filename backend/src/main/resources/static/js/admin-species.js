(() => {
  'use strict';
  const page = document.querySelector('[data-species-page]');
  if (!page) return;
  const api = page.dataset.speciesApi;
  const contextPath = page.dataset.contextPath.replace(/\/$/, '');
  const find = (selector) => page.querySelector(selector);
  const errorBox = find('[data-species-error]');
  let expired = false;
  let changingStatus = false;
  let statusTarget = null;

  function showError(message) {
    errorBox.textContent = message;
    errorBox.hidden = !message;
  }

  async function request(url, options = {}) {
    // Giữ cookie JSESSIONID của cơ chế đăng nhập hiện có, không tạo JWT hay luồng đăng nhập mới.
    // Request ghi phải mang CSRF token từ trang; FormData để trình duyệt tự đặt multipart boundary.
    const headers = new Headers({ Accept: 'application/json', ...options.headers });
    if (options.method && options.method !== 'GET') {
      headers.set(document.querySelector('meta[name="_csrf_header"]').content,
        document.querySelector('meta[name="_csrf"]').content);
    }
    if (options.body && !(options.body instanceof FormData)) headers.set('Content-Type', 'application/json');
    let response;
    try {
      response = await fetch(url, { ...options, headers, credentials: 'same-origin' });
    } catch {
      throw new Error('Không kết nối được máy chủ. Vui lòng kiểm tra kết nối và thử lại.');
    }
    const data = await response.json().catch(() => null);
    if (!response.ok) {
      if (response.status === 401) {
        expired = true;
        find('[data-login-again]').hidden = false;
      }
      const message = response.status === 403 ? 'Không đủ quyền hoặc phiên CSRF đã thay đổi. Vui lòng tải lại trang.'
        : response.status === 413 ? 'Ảnh không được vượt quá 5 MB.'
          : data?.detail || 'Không thực hiện được yêu cầu.';
      throw new Error([message, ...(data?.errors || [])].join('\n'));
    }
    return data;
  }

  const dialog = find('[data-active-dialog]');
  if (dialog) {
    page.addEventListener('click', async (event) => {
      const button = event.target.closest('[data-toggle-active]');
      if (!button || button.disabled || expired || changingStatus) return;
      button.disabled = true;
      try {
        // Đọc lại trạng thái hiện tại trước khi xác nhận, tránh dùng trạng thái cũ trên danh sách.
        statusTarget = await request(api + '/' + button.dataset.id);
        find('[data-active-description]').textContent = (statusTarget.active ? 'Ngừng hiển thị “' : 'Kích hoạt lại “')
          + statusTarget.displayName + '”?' + (statusTarget.active ? ' Mục này sẽ được ẩn khỏi API đọc của ứng dụng.' : '');
        find('[data-active-confirm]').textContent = statusTarget.active ? 'Ngừng hiển thị' : 'Kích hoạt lại';
        find('[data-active-error]').hidden = true;
        dialog.showModal();
      } catch (error) {
        showError(error.message);
      } finally {
        button.disabled = expired;
      }
    });
    find('[data-active-cancel]').addEventListener('click', () => dialog.close());
    dialog.addEventListener('cancel', (event) => { if (changingStatus) event.preventDefault(); });
    find('[data-active-confirm]').addEventListener('click', async () => {
      if (changingStatus || expired || !statusTarget) return;
      changingStatus = true;
      dialog.querySelectorAll('button').forEach((button) => { button.disabled = true; });
      try {
        await request(api + '/' + statusTarget.id + '/active', {
          method: 'PATCH', body: JSON.stringify({ active: !statusTarget.active })
        });
        dialog.close();
        // Tải lại URL hiện tại để Thymeleaf dựng lại dữ liệu và giữ các bộ lọc trên URL.
        window.location.reload();
      } catch (error) {
        const box = find('[data-active-error]');
        box.textContent = error.message;
        box.hidden = false;
      } finally {
        changingStatus = false;
        find('[data-active-confirm]').disabled = expired;
        find('[data-active-cancel]').disabled = false;
      }
    });
  }


  // Danh sách đã có sẵn trong HTML; JavaScript chỉ gửi lại form GET khi đổi kích thước trang.
  find('[data-page-size]')?.addEventListener('change', (event) => event.target.form.requestSubmit());
  page.querySelectorAll('[data-list-cover]').forEach((image) => {
    image.addEventListener('error', () => {
      const placeholder = document.createElement('div');
      placeholder.className = 'species-image-placeholder';
      placeholder.textContent = 'Chưa có ảnh';
      image.replaceWith(placeholder);
    }, { once: true });
  });

  const form = find('[data-species-form]');
  if (!form) return;
  const saveButton = find('[data-save-species]');
  const htmlField = find('[data-wiki-html]');
  let editor;
  let saving = false;

  // Trình duyệt có thể khôi phục form từ bộ nhớ khi bấm Back sau khi lưu; cho phép lưu tiếp.
  window.addEventListener('pageshow', () => {
    saving = false;
    saveButton.disabled = !editor;
    saveButton.textContent = 'Lưu thông tin';
  });

  function isHttpUrl(value) {
    try {
      const url = new URL(value);
      return ['http:', 'https:'].includes(url.protocol) && !url.username && !url.password;
    } catch { return false; }
  }

  function createEditor() {
    if (!window.Quill) throw new Error('Không tải được trình soạn thảo. Vui lòng tải lại trang trước khi sửa.');
    const Delta = Quill.import('delta');
    // Giới hạn định dạng cả khi dán, không chỉ ẩn các nút trên toolbar.
    function allowedDelta(delta) {
      const clean = new Delta();
      for (const operation of delta.ops) {
        if (typeof operation.insert !== 'string') continue;
        const original = operation.attributes || {};
        const attributes = {};
        for (const key of ['bold', 'italic', 'blockquote']) if (original[key]) attributes[key] = true;
        if ([2, 3].includes(original.header)) attributes.header = original.header;
        if (['ordered', 'bullet'].includes(original.list)) attributes.list = original.list;
        if (original.link && isHttpUrl(original.link)) attributes.link = original.link;
        clean.insert(operation.insert, attributes);
      }
      return clean;
    }
    const quill = new Quill('#wikiEditor', {
      theme: 'snow',
      formats: ['header', 'bold', 'italic', 'list', 'link', 'blockquote'],
      modules: {
        toolbar: [[{ header: [2, 3, false] }], ['bold', 'italic'],
          [{ list: 'ordered' }, { list: 'bullet' }], ['link'], ['clean']],
        clipboard: { matchers: [[Node.ELEMENT_NODE, (node, delta) => allowedDelta(delta)]] }
      }
    });
    quill.root.setAttribute('aria-label', 'Nội dung bài Wiki');
    let normalizing = false;
    quill.on('text-change', () => {
      if (normalizing) return;
      const contents = quill.getContents();
      const clean = allowedDelta(contents);
      if (!contents.diff(clean).ops.length) return;
      const selection = quill.getSelection();
      normalizing = true;
      quill.setContents(clean, 'silent');
      if (selection) quill.setSelection(Math.min(selection.index, quill.getLength() - 1), 0, 'silent');
      normalizing = false;
    });
    return quill;
  }


  try {
    editor = createEditor();
    // Thymeleaf đã điền dữ liệu vào form. Chỉ nạp bài Wiki sang Quill, không gọi lại API chi tiết.
    editor.setContents(editor.clipboard.convert({ html: htmlField.value || '' }), 'silent');
  } catch (error) {
    showError(error.message);
    saveButton.disabled = true;
  }

  // Xem trước ảnh vừa chọn; ảnh chỉ được lưu khi bấm Lưu thông tin (ngoài SRS).
  const coverPreview = find('[data-cover-preview]');
  const savedCover = coverPreview.getAttribute('src');
  let previewUrl = null;
  form.elements.coverImage.addEventListener('change', (event) => {
    if (previewUrl) URL.revokeObjectURL(previewUrl);
    const file = event.target.files[0];
    previewUrl = file ? URL.createObjectURL(file) : null;
    const source = previewUrl || savedCover;
    if (source) coverPreview.src = source;
    coverPreview.hidden = !source;
  });

  form.addEventListener('submit', (event) => {
    if (!editor || saving) {
      event.preventDefault();
      return;
    }
    const file = form.elements.coverImage.files[0];
    if (file && (file.size > 5 * 1024 * 1024 || !['image/jpeg', 'image/png'].includes(file.type))) {
      event.preventDefault();
      showError('Vui lòng chọn ảnh JPG/PNG không vượt quá 5 MB.');
      return;
    }
    // Quill không phải input HTML: đồng bộ vào textarea trước khi trình duyệt gửi multipart POST.
    htmlField.value = editor.getText().trim() ? editor.getSemanticHTML() : '';
    saving = true;
    saveButton.disabled = true;
    saveButton.textContent = 'Đang lưu…';
    // Không disable fieldset: input bị disable sẽ không được gửi lên controller.
    // Không preventDefault ở nhánh thành công: trình duyệt tự gửi form, cookie và CSRF token.
  });
})();
