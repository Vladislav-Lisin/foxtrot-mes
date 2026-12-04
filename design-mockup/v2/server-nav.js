(() => {
  const sidebar = document.querySelector('.sidebar');
  if (!sidebar) return;
  const go = (page, params = {}) => {
    const url = new URL(page, location.href);
    const theme = new URLSearchParams(location.search).get('theme');
    if (theme) url.searchParams.set('theme', theme);
    Object.entries(params).forEach(([key, value]) => url.searchParams.set(key, value));
    location.href = url.href;
  };
  const nav = document.createElement('div');
  nav.className = 'server-navigation';
  nav.innerHTML = `<div class="search"><div class="input-wrap"><i data-lucide="search"></i><input class="input" type="search" placeholder="Поиск или @тег" aria-label="Поиск серверов"></div></div>
    <div class="filters"><div class="seg" role="group" aria-label="Фильтр чатов"><button type="button" data-filter="all" aria-pressed="false">Все</button><button type="button" data-filter="personal" aria-pressed="false">Личные</button><button type="button" data-filter="servers" aria-pressed="true">Сервера</button></div></div>`;
  sidebar.prepend(nav);
  const list = document.createElement('div');
  list.className = 'server-list';
  list.hidden = true;
  list.innerHTML = `<div class="server-list-heading"><span>Мои серверы</span><a href="server-create.html">Создать</a></div>
    <button class="chat-item unread" type="button" data-open-server><span class="avatar avatar--plum">СД</span><span class="body"><span class="row1"><span class="name">Серверная директория</span></span><span class="row2"><span class="preview">#новости · Марина: Всем привет!</span><span class="badge">3</span></span></span></button>
    <button class="chat-item" type="button" data-open-server><span class="avatar avatar--teal">КФ</span><span class="body"><span class="row1"><span class="name">Команда Foxtrot</span></span><span class="row2"><span class="preview">12 участников · 2 в голосе</span></span></span></button>
    <button class="chat-item" type="button" data-open-server><span class="avatar avatar--slate">ДК</span><span class="body"><span class="row1"><span class="name">Дизайн-клуб</span></span><span class="row2"><span class="preview">Обсуждения и идеи</span></span></span></button>`;
  sidebar.append(list);
  const account = document.createElement('div');
  account.className = 'account';
  account.innerHTML = `<span class="avatar" style="--size:38px"><img src="assets/avatar-vlad.jpg" alt=""></span>
    <span class="who"><span class="n">Владислав</span><span class="t">@vladislav</span></span>
    <button class="icon-btn" type="button" aria-label="Начать конференцию" data-page="call-entry.html"><i data-lucide="video"></i></button>
    <button class="icon-btn" type="button" aria-label="Создать группу" data-page="panel.html"><i data-lucide="users-round"></i></button>
    <button class="icon-btn" type="button" aria-label="Настройки" data-page="settings.html"><i data-lucide="settings"></i></button>`;
  sidebar.append(account);
  account.querySelectorAll('[data-page]').forEach(button => button.addEventListener('click', () => go(button.dataset.page)));
  const header = sidebar.querySelector('.server-header');
  const channels = sidebar.querySelector('.channel-list');
  const showList = () => { list.hidden = false; if (header) header.hidden = true; if (channels) channels.hidden = true; };
  const showChannels = () => { list.hidden = true; if (header) header.hidden = false; if (channels) channels.hidden = false; };
  nav.querySelectorAll('[data-filter]').forEach(button => button.addEventListener('click', () => {
    if (button.dataset.filter === 'servers') showList();
    else go('panel.html', { filter: button.dataset.filter });
  }));
  list.querySelectorAll('[data-open-server]').forEach(button => button.addEventListener('click', showChannels));
  list.querySelector('a').addEventListener('click', event => { event.preventDefault(); go('server-create.html'); });
  if (header) {
    const back = document.createElement('button');
    back.type = 'button'; back.className = 'server-back'; back.innerHTML = '<i data-lucide="chevron-left"></i> Все серверы';
    back.addEventListener('click', showList); header.prepend(back);
  }
  nav.querySelector('input').addEventListener('input', event => {
    showList(); const query = event.target.value.toLocaleLowerCase('ru');
    list.querySelectorAll('[data-open-server]').forEach(item => { item.hidden = !item.textContent.toLocaleLowerCase('ru').includes(query); });
  });
  if (new URLSearchParams(location.search).get('view') === 'servers') showList();
  if (window.lucide) lucide.createIcons();
})();
