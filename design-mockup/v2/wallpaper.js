(function () {
  var KEY = 'foxtrot-wallpaper';

  var DEFAULTS = [
    {
      id: 'paper',
      label: 'Бумага',
      light: 'url("assets/wallpaper-light.jpg")',
      dark: 'url("assets/wallpaper-dark.jpg")'
    },
    {
      id: 'wave',
      label: 'Живая волна',
      light: 'radial-gradient(ellipse at 65% 50%, #ddd7ff 0%, #ecebfa 43%, #f8f7fc 75%)',
      dark: 'radial-gradient(ellipse at 65% 50%, #161735 0%, #0d1024 55%, #090c19 100%)'
    },
    {
      id: 'liquid',
      label: 'Жидкая волна',
      light: 'radial-gradient(ellipse at 65% 50%, #eae5fa 0%, #f3f0f9 55%, #faf9fc 100%)',
      dark: 'radial-gradient(ellipse at 65% 50%, #100e1d 0%, #080710 65%, #05050a 100%)'
    },
    {
      id: 'indigo',
      label: 'Индиго',
      light: 'radial-gradient(circle at 18% 18%, rgba(91, 87, 217, 0.14), transparent 42%), linear-gradient(135deg, #f2f2ff 0%, #e4e5ff 50%, #eef6ff 100%)',
      dark: 'radial-gradient(circle at 18% 18%, rgba(179, 166, 255, 0.18), transparent 42%), linear-gradient(135deg, #16152b 0%, #1d1a3a 50%, #121826 100%)'
    },
    {
      id: 'sage',
      label: 'Шалфей',
      light: 'radial-gradient(circle at 80% 20%, rgba(63, 154, 98, 0.14), transparent 44%), linear-gradient(135deg, #eef6f0 0%, #e1ede4 50%, #f6f4ea 100%)',
      dark: 'radial-gradient(circle at 80% 20%, rgba(111, 191, 139, 0.16), transparent 44%), linear-gradient(135deg, #141d17 0%, #1a2620 50%, #121815 100%)'
    },
    {
      id: 'sand',
      label: 'Песок',
      light: 'radial-gradient(circle at 24% 78%, rgba(194, 147, 47, 0.14), transparent 46%), linear-gradient(135deg, #f8f2e7 0%, #efe6d6 50%, #f6f3ec 100%)',
      dark: 'radial-gradient(circle at 24% 78%, rgba(220, 178, 100, 0.16), transparent 46%), linear-gradient(135deg, #221d15 0%, #2a2318 50%, #191612 100%)'
    },
    {
      id: 'sky',
      label: 'Небо',
      light: 'radial-gradient(circle at 70% 24%, rgba(74, 127, 193, 0.14), transparent 46%), linear-gradient(135deg, #ebf3fb 0%, #dcebf8 50%, #eef6ff 100%)',
      dark: 'radial-gradient(circle at 70% 24%, rgba(121, 174, 224, 0.18), transparent 46%), linear-gradient(135deg, #111b27 0%, #16283a 50%, #0e151f 100%)'
    },
    {
      id: 'rose',
      label: 'Роза',
      light: 'radial-gradient(circle at 30% 30%, rgba(154, 95, 134, 0.12), transparent 46%), linear-gradient(135deg, #f9eef4 0%, #f1e0ea 50%, #f7f1f4 100%)',
      dark: 'radial-gradient(circle at 30% 30%, rgba(214, 150, 190, 0.16), transparent 46%), linear-gradient(135deg, #241820 0%, #2c1c28 50%, #1a1319 100%)'
    }
  ];

  function isDark() {
    return document.documentElement.classList.contains('dark');
  }

  function find(id) {
    for (var i = 0; i < DEFAULTS.length; i++) {
      if (DEFAULTS[i].id === id) return DEFAULTS[i];
    }
    return DEFAULTS[0];
  }

  function get() {
    try {
      return localStorage.getItem(KEY) || DEFAULTS[0].id;
    } catch (e) {
      return DEFAULTS[0].id;
    }
  }

  function apply(id) {
    var option = find(id || get());
    var value = isDark() ? option.dark : option.light;
    document.documentElement.style.setProperty('--wallpaper', value);
    document.documentElement.dataset.wallpaper = option.id;
  }

  function set(id) {
    try {
      localStorage.setItem(KEY, id);
    } catch (e) {}
    apply(id);
  }

  window.FoxtrotWallpapers = {
    options: DEFAULTS,
    get: get,
    set: set,
    apply: apply,
    isDark: isDark
  };

  apply();

  if (window.MutationObserver) {
    new MutationObserver(function () { apply(); })
      .observe(document.documentElement, { attributes: true, attributeFilter: ['class'] });
  }
})();
