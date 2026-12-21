// RPG Maker MV/MZ only. Use the game's own load scene and validation, once.
(function () {
    "use strict";
    var deadline = Date.now() + 35000, opening = false;
    function stop() {
        clearInterval(timer);
        window.removeEventListener("pointerdown", stop, true);
        window.removeEventListener("keydown", stop, true);
    }
    var timer = setInterval(function () {
        try {
            if (Date.now() > deadline) return stop();
            if (!window.SceneManager || !window.Scene_Title || !window.Scene_Load || !window.DataManager) return;
            var scene = SceneManager._scene;
            if (!scene || SceneManager.isSceneChanging() || !scene.isActive()) return;
            if (scene instanceof Scene_Title && !opening) {
                if (!scene._commandWindow || !scene._commandWindow.active) return;
                if (!DataManager.isAnySavefileExists() || !scene._commandWindow.isContinueEnabled()) return stop();
                opening = true;
                scene._commandWindow.selectSymbol("continue");
                if (scene._commandWindow.currentSymbol() !== "continue") return stop();
                scene._commandWindow.processOk();
            } else if (opening && scene instanceof Scene_Load) {
                var list = scene._listWindow;
                if (!list || !list.active) return;
                stop();
                var id = DataManager.latestSavefileId();
                var index = list.savefileIdToIndex ? list.savefileIdToIndex(id) : id - 1;
                if (!(index >= 0 && index < list.maxItems())) return;
                list.select(index);
                if (scene.savefileId() !== id || !list.isCurrentItemEnabled()) return;
                list.processOk();
            } else if (window.Scene_Map && scene instanceof Scene_Map) stop();
        } catch (_) { stop(); }
    }, 180);
    window.addEventListener("pointerdown", stop, true);
    window.addEventListener("keydown", stop, true);
})();
