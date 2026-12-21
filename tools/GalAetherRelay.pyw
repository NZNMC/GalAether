"""GalAether 手动存档接力。仅处理玩家选定的本地目录，没有网络请求。"""
import hashlib
import json
import os
import re
import shutil
import tempfile
import zipfile
from datetime import datetime
from pathlib import Path

LIMIT = 128 * 1024 * 1024
ROOTS = {"save": "save", "savedata": "savedata", "saves": "saves", "mv": "www/save",
         "renpy": "game/saves", "kr": "savedata", "scoped": "save", "tyrano": "save", "slots": "."}
SUFFIXES = set("sav save dat ksd asd png jpg jpeg bmp webp bin json ini rpgsave rmmzsave lsd sud sco gsd sdt ons sid sl2 txt cfg xml log".split())
SLOT = re.compile(r"(?:save\d*|global|gloval|kidoku|envdata|NScrflog|NScrllog|NScrfile|system)\.(?:dat|sav|rpgsave|rmmzsave|lsd|bin|ksd|ons)", re.I)


def signature(game):
    types = {"exe","xp3","nsa","arc","rpa","pfs","pak","asar","rgss3a","tjs","ain"}
    markers = [f for f in game.iterdir() if f.is_file() and f.resolve() == f and f.stat().st_size
               and (f.suffix.lower()[1:] in types or f.name.lower() in {"nscript.dat","00.txt","0.txt","game.ini"})
               and not re.match(r"^(?:save|system|global|envdata|kidoku|config|log|setting|readme|unins)",f.name,re.I)]
    projects = ["resources/app/www/data/System.json", "resources/app/data/System.json",
                "www/data/System.json", "data/System.json", "www/js/plugins.js", "js/plugins.js",
                "game/script.rpyc", "game/script.rpy", "data/system/Config.tjs", "www/package.json", "package.json"]
    files = [game / name for name in projects]
    content = [f for f in files if f.is_file() and f.resolve() == f and f.stat().st_size]
    archives = [f for f in (game / "game").glob("*.rpa") if f.is_file() and f.resolve() == f]
    content.extend(sorted(archives,key=lambda f:f.name.encode("utf-16-be"))[:6])
    generic = {"game.exe","nw.exe","launcher.exe","krkr.exe","krkrz.exe","start.exe","player.exe"}
    if not content and all(f.name.lower() in generic for f in markers):
        raise ValueError("无法确认游戏版本，请选择未改动主程序和主包的游戏目录")
    result = hashlib.sha256()
    for file in sorted(markers,key=lambda f:f.name.encode("utf-16-be"))[:12] + content:
        n = file.stat().st_size
        result.update(f"{file.relative_to(game).as_posix()}\0{n}\0".encode())
        with file.open("rb") as src:
            result.update(src.read(4096))
            if n > 4096:
                src.seek(n-4096)
                result.update(src.read(4096))
    return result.hexdigest()


def target(game, key):
    group, _, name = key.partition("/")
    parts = name.split("/")
    if group not in ROOTS or len(parts) > 5 or len(name) > 240:
        raise ValueError("不支持的存档位置")
    for part in parts:
        if (not part or part.startswith(".") or part.endswith(".") or part.strip() != part
                or any(c in '<>:"\\|?*' or ord(c) < 32 for c in part)
                or re.fullmatch(r"(?:CON|PRN|AUX|NUL|COM[1-9]|LPT[1-9])", part.split(".")[0], re.I)):
            raise ValueError("不支持的文件名")
    if group == "slots":
        if not SLOT.fullmatch(name):
            raise ValueError("不是存档槽")
    elif not (group == "renpy" and parts[-1] == "persistent") and Path(name).suffix.lower()[1:] not in SUFFIXES:
        raise ValueError("不支持的存档类型")
    dest = game / ROOTS[group] / name
    if dest.resolve() != dest or (dest.exists() and not dest.is_file()):
        raise ValueError("不能通过链接写入其他位置")
    return dest


def journal(game):
    local = Path(os.environ.get("LOCALAPPDATA",Path.home())) / "GalAether" / "relay"
    local.mkdir(parents=True,exist_ok=True)
    return local / (hashlib.sha256(os.path.normcase(str(game)).encode()).hexdigest() + ".json")


def file_hash(file):
    if not file.exists():
        return None
    if file.stat().st_size > LIMIT:
        raise ValueError("存档过大")
    return hashlib.sha256(file.read_bytes()).hexdigest()


def recover(game):
    marker = journal(game)
    if not marker.exists():
        return
    data = json.loads(marker.read_text(encoding="utf-8"))
    old = Path(data["backup"])
    if old.parent != game.parent or not old.name.startswith("GalAether-恢复前-") or old.resolve() != old:
        raise ValueError("恢复路径不匹配")
    for key, before, after in data["changes"]:
        dest = target(game,key)
        current = file_hash(dest)
        if current == before:
            continue
        if current != after:
            raise ValueError("上次接力中断后文件发生变化，已保留备份和现场，请检查 " + str(old))
        if before is None:
            dest.unlink()
        else:
            original = old / dest.relative_to(game)
            if original.resolve() != original or file_hash(original) != before:
                raise ValueError("无法校验上次的备份")
            with tempfile.TemporaryDirectory(dir=dest.parent) as stage:
                temp = Path(stage) / "previous"
                shutil.copy2(original,temp)
                os.replace(temp,dest)
    marker.unlink()


def export_game(game, output, kr=False):
    game = game.resolve(strict=True)
    recover(game)
    if output.exists() or game in output.resolve().parents:
        raise ValueError("请选择游戏文件夹以外的新文件，避免覆盖已有文件")
    parts = []
    total = 0
    with tempfile.TemporaryDirectory(dir=output.parent) as temp:
        archive = Path(temp) / "session.zip"
        with zipfile.ZipFile(archive, "x", zipfile.ZIP_DEFLATED) as z:
            for group in ("slots", "save", "savedata", "saves", "mv", "renpy"):
                base = game / ROOTS[group]
                if not base.is_dir() or base.resolve() != base:
                    continue
                for folder, dirs, names in os.walk(base, followlinks=False):
                    here = Path(folder)
                    dirs[:] = [d for d in dirs if not d.startswith(".") and (here / d).resolve() == here / d]
                    if group == "slots" or len(here.relative_to(base).parts) >= 4:
                        dirs.clear()
                    for name in names:
                        file = here / name
                        prefix = "kr" if kr and group == "savedata" else group
                        key = prefix + "/" + file.relative_to(base).as_posix()
                        try:
                            target(game, key)
                        except ValueError:
                            continue
                        if file == output or file.stat().st_size + total > LIMIT or len(parts) >= 512:
                            raise ValueError("请把导出包放在游戏目录之外，每包最多 512 个文件和 128 MiB")
                        data = file.read_bytes()
                        total += len(data)
                        parts.append(dict(path=key, size=len(data), hash=hashlib.sha256(data).hexdigest()))
                        z.writestr(key, data)
            if not parts:
                raise ValueError("未识别存档。请先在游戏内保存，或检查是否选中了游戏根目录。")
            z.writestr("galaether.json", json.dumps(dict(format=1, game=game.name, identity=signature(game), parts=parts), ensure_ascii=False))
        with archive.open("rb") as src, output.open("xb") as dst:
            shutil.copyfileobj(src, dst)
    return len(parts)


def import_game(game, source, approve):
    game = game.resolve(strict=True)
    recover(game)
    if source.stat().st_size > LIMIT + 2 * 1024 * 1024:
        raise ValueError("存档包太大")
    with zipfile.ZipFile(source) as z, tempfile.TemporaryDirectory(dir=game) as work:
        items = z.infolist()
        if not 2 <= len(items) <= 513 or items[-1].filename != "galaether.json" or items[-1].file_size > 524288:
            raise ValueError("未识别的存档包")
        info = json.loads(z.read(items[-1]))
        if info["format"] != 1 or info["identity"] != signature(game) or info["game"] != game.name or len(info["parts"]) != len(items)-1:
            raise ValueError("版本或游戏文件夹名不一致")
        if sum(i.file_size for i in items) > LIMIT + 524288:
            raise ValueError("解压后数据过大")
        plan = {}
        for i, (item, part) in enumerate(zip(items[:-1], info["parts"])):
            dest = target(game, item.filename)
            if dest in plan or dest == source.resolve() or item.filename != part["path"] or item.file_size != part["size"]:
                raise ValueError("存档清单冲突")
            data = z.read(item)
            if hashlib.sha256(data).hexdigest() != part["hash"]:
                raise ValueError("内容验证失败")
            staged = Path(work) / str(i)
            staged.write_bytes(data)
            plan[dest] = staged
        if not approve(len(plan), sum(dest.exists() for dest in plan)):
            return None
        previous = Path(tempfile.mkdtemp(prefix="GalAether-恢复前-" + datetime.now().strftime("%Y%m%d-%H%M%S-"),dir=game.parent))
        for dest in plan:
            if dest.exists():
                copy = previous / dest.relative_to(game)
                copy.parent.mkdir(parents=True,exist_ok=True)
                shutil.copy2(dest,copy)
        marker = journal(game)
        changes = [(item.filename,file_hash(previous / dest.relative_to(game)),file_hash(staged))
                   for item,(dest,staged) in zip(items[:-1],plan.items())]
        with tempfile.NamedTemporaryFile(mode="w",encoding="utf-8",delete=False,dir=marker.parent) as pending:
            json.dump(dict(backup=str(previous),changes=changes),pending)
            pending.flush()
            os.fsync(pending.fileno())
        os.rename(pending.name,marker)
        try:
            for (dest, staged), (_, before, _) in zip(plan.items(),changes):
                if file_hash(dest) != before:
                    raise ValueError("文件已发生变化，请先退出游戏")
                dest.parent.mkdir(parents=True,exist_ok=True)
                if dest.resolve() != dest:
                    raise ValueError("目标路径发生变化")
                os.replace(staged,dest)
            marker.unlink()
        except Exception as error:
            recover(game)
            raise OSError(f"写入失败，原文件备份于 {previous}") from error
        return previous


def main():
    import tkinter as tk
    from tkinter import filedialog as fd, messagebox as mb, ttk
    win = tk.Tk()
    win.title("GalAether · 存档接力")
    win.resizable(False,False)
    box = ttk.Frame(win,padding=26)
    box.pack()
    ttk.Label(box,text="在另一台设备继续",font=("Microsoft YaHei UI",17,"bold")).pack(anchor="w")
    ttk.Label(box,text="先退出游戏，选择含 EXE 的文件夹。两端文件夹名和游戏版本需一致。\n仅处理游戏目录中的常见存档，未支持的存档不会被迁移。").pack(pady=14)
    kr = tk.BooleanVar()
    ttk.Checkbutton(box,text="导出给安卓 Kirikiroid2（savedata → KR 存档）",variable=kr).pack(anchor="w",pady=4)

    def choose(send):
        path = fd.askdirectory(title="选择游戏文件夹",mustexist=True)
        if not path:
            return
        try:
            if send:
                output = fd.asksaveasfilename(title="另存为新的存档包",initialfile="GalAether-" + datetime.now().strftime("%Y%m%d-%H%M%S") + ".zip",defaultextension=".zip")
                if output:
                    count = export_game(Path(path),Path(output),kr.get())
                    mb.showinfo("导出成功",f"已打包 {count} 个文件。在手机的游戏空间中选择接力，再导入存档包。")
            else:
                source = fd.askopenfilename(title="选择可信的存档包",filetypes=[("GalAether","*.zip")])
                if source:
                    old = import_game(Path(path),Path(source),lambda count, clash: mb.askyesno("确认恢复",
                        f"将导入 {count} 个文件，覆盖 {clash} 个同名文件。覆盖前会备份。\n请确认存档来自自己的设备，且游戏已退出。"))
                    if old:
                        mb.showinfo("接力完成",f"请启动游戏读档。原文件保留在\n{old}")
        except Exception as error:
            mb.showerror("操作未完成",str(error))
    for label,send in [("导出电脑存档",True),("接收手机存档",False)]:
        ttk.Button(box,text=label,command=lambda v=send:choose(v)).pack(fill="x",pady=5)
    win.mainloop()


if __name__ == "__main__":
    main()
