(() => {
    const features = [
        'clientsettings',
        'displaylanguage',
        'downloadmanagement',
        'exit',
        'externallinks',
        'filedownload',
        'fileinput',
        'htmlaudioautoplay',
        'htmlvideoautoplay',
        'remotecontrol',
        'subtitleappearancesettings',
        'subtitleburnsettings'
    ];

    const info = JSON.parse(window.JellyDrax.getDeviceInformation());

    function session() {
        try {
            const api = window.ApiClient;
            if (api) {
                return {
                    serverUrl: api.serverAddress(),
                    token: api.accessToken(),
                    userId: api.getCurrentUserId(),
                    deviceId: info.deviceId
                };
            }
        } catch (e) { /* fall through */ }
        try {
            const creds = JSON.parse(window.localStorage.getItem('jellyfin_credentials'));
            const s = creds.Servers[0];
            return { serverUrl: s.ManualAddress || s.LocalAddress || s.RemoteAddress, token: s.AccessToken, userId: s.UserId, deviceId: info.deviceId };
        } catch (e) {
            return {};
        }
    }

    function slim(items) {
        return items.map(i => ({
            url: i.url,
            itemId: i.itemId || (i.item && i.item.Id),
            title: i.title || (i.item && i.item.Name),
            filename: i.filename
        }));
    }

    window.NativeShell = {
        enableFullscreen() { window.JellyDrax.enableFullscreen(); },
        disableFullscreen() { window.JellyDrax.disableFullscreen(); },
        openUrl(url, target) { window.JellyDrax.openUrl(url); },
        downloadFile(item) {
            window.JellyDrax.downloadFiles(JSON.stringify(slim([item])), JSON.stringify(session()));
        },
        downloadFiles(items) {
            window.JellyDrax.downloadFiles(JSON.stringify(slim(items)), JSON.stringify(session()));
        },
        openDownloadManager() { window.JellyDrax.openDownloadManager(JSON.stringify(session())); },
        openClientSettings() { window.JellyDrax.openClientSettings(); },
        selectServer() { window.JellyDrax.openServerSelection(); },
        getPlugins() { return []; },
        onLocalUserSignedIn(user, accessToken) {
            window.JellyDrax.onSession(JSON.stringify(session()));
        },
        onLocalUserSignedOut() {}
    };

    window.NativeShell.AppHost = {
        init() {
            return { deviceId: info.deviceId, deviceName: info.deviceName, appName: info.appName, appVersion: info.appVersion };
        },
        getDefaultLayout() { return 'mobile'; },
        supports(command) { return features.includes(String(command).toLowerCase()); },
        getDeviceProfile(profileBuilder) { return profileBuilder(); },
        deviceName() { return info.deviceName; },
        deviceId() { return info.deviceId; },
        appName() { return info.appName; },
        appVersion() { return info.appVersion; },
        exit() { window.JellyDrax.exitApp(); }
    };

    // Report the session to the app so offline progress can be synced later.
    let tries = 0;
    const t = setInterval(() => {
        const s = session();
        if (s.token && s.userId) { window.JellyDrax.onSession(JSON.stringify(s)); clearInterval(t); }
        if (++tries > 120) clearInterval(t);
    }, 2000);
})();
