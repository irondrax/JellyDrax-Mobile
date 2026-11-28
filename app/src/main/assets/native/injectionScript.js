(() => {
    const scripts = [
        '/native/nativeshell.js',
        '/native/jellydrax.js',
        document.currentScript.src.concat(document.currentScript.src.includes('?') ? '&' : '?', 'deferred=true&ts=', Date.now())
    ];
    for (const script of scripts) {
        const el = document.createElement('script');
        el.src = script;
        el.charset = 'utf-8';
        el.setAttribute('defer', '');
        document.body.appendChild(el);
    }
    document.currentScript.remove();
})();
