(() => {
  'use strict';
  const context = document.body.dataset.noteContext || '';
  const csrf = document.body.dataset.csrf;
  const pending = new WeakSet();
  document.querySelectorAll('.tn-tip-media>img').forEach(image => {
    const failed=()=>{image.hidden=true;const box=image.parentElement;box.querySelector('.tn-tip-photo-empty')?.removeAttribute('hidden');box.querySelector('.tn-tip-photo-label')?.setAttribute('hidden','');};
    image.addEventListener('error',failed);if(image.complete&&image.naturalWidth===0)failed();
  });
  async function request(url, options = {}) {
    const response = await fetch(url, {credentials: 'same-origin', ...options});
    let data;
    try { data = await response.json(); }
    catch { throw new Error('응답을 확인할 수 없어요. 입력값은 유지됩니다. 다시 시도해 주세요.'); }
    if (!response.ok) {
      const error = new Error(data.message || '저장하지 못했어요. 다시 시도해 주세요.');
      error.fields = data.fields || {};
      throw error;
    }
    return data;
  }
  function message(form, text) {
    const box = form.querySelector('[data-message]') || document.querySelector('[data-message]');
    if (box) { box.textContent = text; if (text) box.focus(); }
  }
  function errors(form, fields) {
    form.querySelectorAll('[data-error]').forEach(box => { box.textContent = fields[box.dataset.error] || ''; });
    form.querySelectorAll('input,textarea,select').forEach(input => {
      const key = input.name === 'placeLabel' ? 'placeId' : input.name;
      input.setAttribute('aria-invalid', fields[key] ? 'true' : 'false');
    });
  }
  function params(data) {
    const params = new URLSearchParams();
    for (const key of ['q', 'tag', 'sort', 'page']) if (data.get(key)) params.set(key, data.get(key));
    return params;
  }
  document.querySelectorAll('#tn-editor, .tn-async').forEach(form => {
    form.addEventListener('submit', async event => {
      event.preventDefault();
      if (pending.has(form)) return;
      if (form.hasAttribute('data-delete') && !window.confirm('이 여행자 메모를 삭제할까요?')) return;
      if (!form.reportValidity()) return;
      pending.add(form);
      const buttons = [...form.querySelectorAll('button[type=submit]')];
      buttons.forEach(button => { button.disabled = true; });
      const data = new FormData(form);
      const body = Object.fromEntries(data);
      body.tags = data.getAll('tags');
      for (const key of ['postId', 'placeId', 'reportId']) if (body[key] !== undefined) body[key] = Number(body[key]);
      if (body.action === 'HELPFUL') body.helpful = data.get('helpful') === 'true';
      // Identity, role, and display-only place labels are never sent as authority.
      delete body._csrf;
      delete body.placeLabel;
      errors(form, {}); message(form, '');
      try {
        const result = await request(`${context}/api/travel-notes`, {
          method: 'POST', headers: {'Content-Type': 'application/json', 'X-CSRF-Token': csrf}, body: JSON.stringify(body)
        });
        if (body.action === 'HELPFUL') {
          const button = buttons[0];
          button.setAttribute('aria-pressed', String(result.helped));
          button.querySelector('[data-help-count]').textContent = result.helpfulCount;
          form.elements.helpful.value = String(!result.helped);
          message(form, result.helped ? '도움 표시를 저장했어요.' : '도움 표시를 취소했어요.');
        } else if (body.action === 'REPORT') {
          message(form, result.created ? '신고를 접수했어요. 관리자가 확인합니다.' : '이미 신고한 글이에요.');
          buttons.forEach(button => { button.dataset.completed = 'true'; });
        } else if (body.action === 'MODERATE') {
          window.location.reload();
        } else {
          const query = params(data);
          let url = `${context}/travel-notes`;
          if (body.action !== 'DELETE') { url += '/view'; query.set('id', result.postId); }
          window.location.assign(`${url}?${query}`);
        }
      } catch (error) {
        errors(form, error.fields || {});
        message(form, error.message || '연결할 수 없어요. 입력값은 유지됩니다. 다시 시도해 주세요.');
      } finally {
        pending.delete(form);
        buttons.forEach(button => { button.disabled = button.dataset.completed === 'true'; });
      }
    });
  });
  const input = document.querySelector('#tn-place');
  const selected = document.querySelector('#tn-place-id');
  const search = document.querySelector('#tn-place-search');
  const results = document.querySelector('#tn-place-results');
  if (!input || !selected || !search || !results) return;
  let revision = 0;
  input.addEventListener('input', () => { selected.value = ''; revision++; results.replaceChildren(); });
  input.addEventListener('keydown', event => { if (event.key === 'Enter') { event.preventDefault(); search.click(); } });
  search.addEventListener('click', async () => {
    const query = input.value.trim();
    const current = ++revision;
    results.textContent = '';
    if (query.length < 2 || query.length > 80) { results.textContent = '검색어를 2~80자로 입력해 주세요.'; return; }
    search.disabled = true;
    try {
      const data = await request(`${context}/api/travel-notes?action=PLACES&q=${encodeURIComponent(query)}`);
      if (revision !== current) return;
      if (!data.items.length) { results.textContent = '등록된 여행지가 없어요. 다른 검색어로 찾아보세요.'; return; }
      data.items.forEach(place => {
        const button = document.createElement('button');
        button.type = 'button'; button.textContent = `${place.name} · ${place.region}`;
        button.addEventListener('click', () => {
          input.value = button.textContent; selected.value = place.placeId; revision++;
          results.replaceChildren();
          document.querySelector('[data-error=placeId]').textContent = '';
          input.setAttribute('aria-invalid', 'false');
          input.focus();
        });
        results.append(button);
      });
    } catch (error) { if (revision === current) results.textContent = error.message; }
    finally { search.disabled = false; }
  });
})();
