#!/usr/bin/env python3
import argparse
import json
import os
import re
import subprocess
import sys
import time
from datetime import datetime, timedelta
from pathlib import Path

STAGES = ["new", "spec", "plan", "build", "review", "qa", "deliver", "done", "blocked", "parked"]
BUSY = {"spec", "plan", "build", "review", "qa", "deliver"}
SIZES = {"s", "m", "l"}
RISKS = {"low", "normal"}
DELIVERY = {"manual", "auto"}


def git(args, cwd=None, check=False):
    return subprocess.run(
        ["git"] + args, cwd=str(cwd) if cwd else None, capture_output=True, text=True, timeout=60,
        check=check,
    ).stdout.strip()


def repo_root():
    common = git(["rev-parse", "--path-format=absolute", "--git-common-dir"])
    if common:
        main = Path(common).parent
        if (main / ".claude").is_dir():
            return main
    here = Path(__file__).resolve()
    for p in here.parents:
        if (p / ".claude").is_dir() and (p / ".git").exists():
            return p
    return Path.cwd()


def work_root():
    top = git(["rev-parse", "--show-toplevel"])
    return Path(top) if top else Path.cwd()


def store(root):
    d = root / ".claude" / "local" / "factory"
    d.mkdir(parents=True, exist_ok=True)
    return d


def now():
    return datetime.now().strftime("%Y-%m-%d %H:%M")


def append(path, record):
    record["ts"] = now()
    with open(path, "a", encoding="utf-8") as fh:
        fh.write(json.dumps(record, ensure_ascii=False) + "\n")
    return record


def read_events(path):
    if not path.exists():
        return []
    out = []
    for line in path.read_text(encoding="utf-8").splitlines():
        line = line.strip()
        if not line:
            continue
        try:
            out.append(json.loads(line))
        except json.JSONDecodeError:
            continue
    return out


def fold(events, key="slug"):
    state = {}
    for e in events:
        k = e.get(key)
        if not k:
            continue
        state.setdefault(k, {}).update({x: y for x, y in e.items() if y is not None})
    return state


def board_items(d):
    return fold(read_events(d / "board.jsonl"))


def inbox_items(d):
    return fold(read_events(d / "inbox.jsonl"), key="qid")


def cmd_add(args, root, d):
    if args.size not in SIZES:
        sys.exit(f"size: {sorted(SIZES)}")
    if args.risk not in RISKS:
        sys.exit(f"risk: {sorted(RISKS)}")
    if args.deliver not in DELIVERY:
        sys.exit(f"deliver: {sorted(DELIVERY)}")
    items = board_items(d)
    if args.slug in items:
        sys.exit(f"slug {args.slug} уже на доске")
    rec = append(
        d / "board.jsonl",
        {
            "slug": args.slug,
            "epic": args.epic,
            "title": args.title,
            "stage": "new",
            "size": args.size,
            "risk": args.risk,
            "deliver": args.deliver,
            "note": args.note or "",
        },
    )
    print(f"+ {rec['slug']} [{rec['epic']}] {rec['size']}/{rec['risk']}/{rec['deliver']}")


def cmd_move(args, root, d):
    if args.stage not in STAGES:
        sys.exit(f"stage: {STAGES}")
    items = board_items(d)
    if args.slug not in items:
        sys.exit(f"нет карточки {args.slug}")
    rec = {"slug": args.slug, "stage": args.stage}
    if args.note:
        rec["note"] = args.note
    if args.worktree:
        rec["worktree"] = str(Path(args.worktree).resolve())
    if args.deliver:
        if args.deliver not in DELIVERY:
            sys.exit(f"deliver: {sorted(DELIVERY)}")
        rec["deliver"] = args.deliver
    append(d / "board.jsonl", rec)
    print(f"{args.slug}: {items[args.slug].get('stage')} -> {args.stage}")


def cmd_list(args, root, d):
    items = board_items(d)
    rows = [i for i in items.values() if not args.epic or i.get("epic") == args.epic]
    if args.stage:
        rows = [i for i in rows if i.get("stage") == args.stage]
    if not rows:
        print("доска пуста")
        return
    rows.sort(key=lambda i: (STAGES.index(i.get("stage", "new")), i.get("epic", ""), i.get("slug")))
    for i in rows:
        note = f" · {i['note']}" if i.get("note") else ""
        print(
            f"{i.get('stage','new'):8} {i.get('epic',''):20} {i.get('slug'):28} "
            f"{i.get('size','m')}/{i.get('risk','normal')}/{i.get('deliver','manual')} "
            f"{i.get('title','')}{note}"
        )


def in_flight(items):
    return [i for i in items.values() if i.get("stage") in BUSY]


def ready(items):
    return [i for i in items.values() if i.get("stage") == "new"]


def cmd_next(args, root, d):
    items = board_items(d)
    busy = in_flight(items)
    if busy and not args.force:
        print("занято: " + ", ".join(f"{i['slug']}({i['stage']})" for i in busy))
        return 1
    free = ready(items)
    if not free:
        print("нет карточек в new")
        return 1
    free.sort(key=lambda i: ({"s": 0, "m": 1, "l": 2}[i.get("size", "m")], i.get("slug")))
    i = free[0]
    print(json.dumps(i, ensure_ascii=False))
    return 0


def cmd_ask(args, root, d):
    qid = f"q{int(time.time())}-{len(inbox_items(d)) + 1}"
    due = (datetime.now() + timedelta(hours=args.hours)).strftime("%Y-%m-%d %H:%M")
    append(
        d / "inbox.jsonl",
        {
            "qid": qid,
            "slug": args.slug,
            "q": args.q,
            "default": args.default,
            "due": due,
            "state": "open",
            "blocking": bool(args.blocking),
        },
    )
    print(f"{qid} · до {due} · дефолт: {args.default or '(нет, ждёт человека)'}")


def cmd_inbox(args, root, d):
    items = inbox_items(d)
    rows = [q for q in items.values() if q.get("state") == "open"]
    if args.due:
        rows = [
            q
            for q in rows
            if q.get("default") and not q.get("blocking") and q.get("due", "") <= now()
        ]
    if not rows:
        print("пусто")
        return 1
    for q in sorted(rows, key=lambda q: q.get("due", "")):
        mark = "!" if q.get("blocking") or not q.get("default") else " "
        print(f"{mark}{q['qid']} [{q.get('slug','-')}] до {q.get('due')} — {q['q']}")
        print(f"   дефолт: {q.get('default') or '(нет)'}")
    return 0


def cmd_answer(args, root, d):
    items = inbox_items(d)
    if args.qid not in items:
        sys.exit(f"нет вопроса {args.qid}")
    q = items[args.qid]
    text = args.text
    if args.apply_default:
        if not q.get("default"):
            sys.exit(f"{args.qid}: дефолта нет, нужен ответ человека")
        if q.get("blocking"):
            sys.exit(f"{args.qid}: вопрос блокирующий, дефолт запрещён")
        text = q["default"]
    if not text:
        sys.exit("нужен текст ответа или --apply-default")
    append(
        d / "inbox.jsonl",
        {"qid": args.qid, "state": "answered", "answer": text, "by": "default" if args.apply_default else "human"},
    )
    print(f"{args.qid}: {text}")


def agents_rows(cwd=None):
    try:
        raw = subprocess.run(
            ["claude", "agents", "--json"], capture_output=True, text=True, timeout=25
        ).stdout
        data = json.loads(raw)
    except Exception:
        return None
    rows = data if isinstance(data, list) else data.get("agents") or data.get("sessions") or []
    if cwd:
        rows = [r for r in rows if r.get("cwd") == str(cwd)]
    return rows


def cmd_tick(args, root, d):
    items = board_items(d)
    busy = in_flight(items)
    due = [
        q
        for q in inbox_items(d).values()
        if q.get("state") == "open"
        and q.get("default")
        and not q.get("blocking")
        and q.get("due", "") <= now()
    ]
    waiting = [
        q
        for q in inbox_items(d).values()
        if q.get("state") == "open" and (q.get("blocking") or not q.get("default"))
    ]
    free = ready(items)
    scope = args.cwd or (busy[0].get("worktree") if busy else None)
    rows = agents_rows(scope) if scope else []
    seen_path = d / "tick-seen.json"
    try:
        prev = json.loads(seen_path.read_text(encoding="utf-8"))
    except Exception:
        prev = {}
    cur, stalled = {}, []
    for r in rows or []:
        key = str(r.get("id") or r.get("name"))
        st = r.get("state")
        cur[key] = st
        if st in ("idle", "blocked") and prev.get(key) != st:
            stalled.append(f"{r.get('name') or key}:{st}")
    seen_path.write_text(json.dumps(cur, ensure_ascii=False), encoding="utf-8")

    lines = []
    if due:
        lines.append(f"вопросов с истёкшим сроком: {len(due)} ({', '.join(q['qid'] for q in due)})")
    if stalled:
        lines.append("сессии без работы: " + ", ".join(stalled))
    if busy:
        lines.append("в работе: " + ", ".join(f"{i['slug']}({i['stage']})" for i in busy))
    elif free:
        lines.append(f"свободно, готова карточка: {free[0]['slug']}")
    if waiting:
        lines.append(f"ждут человека: {len(waiting)}")

    if not lines:
        print("тихо")
        return 0
    print("\n".join(lines))
    needs_claude = bool(due or stalled or (free and not busy))
    return 10 if needs_claude else 0


JOURNAL_TAGS = ("пользователь", "решение", "сессия", "принято", "находка", "правка", "golden")
LINE = re.compile(r"^- (\d{4}-\d{2}-\d{2} \d{2}:\d{2}) \[([^\]]+)\] (.*)$")


def journal_spans(root, days):
    cutoff = datetime.now() - timedelta(days=days)
    runs = {}
    base = root / ".claude" / "local"
    for jr in sorted(base.glob("*/journal.md")):
        entries = []
        for line in jr.read_text(encoding="utf-8", errors="replace").splitlines():
            m = LINE.match(line)
            if not m:
                continue
            try:
                t = datetime.strptime(m.group(1), "%Y-%m-%d %H:%M")
            except ValueError:
                continue
            if t < cutoff:
                continue
            entries.append((t, m.group(2).strip(), m.group(3)))
        if entries:
            runs[jr.parent.name] = sorted(entries)
    return runs


def cmd_stats(args, root, d):
    runs = journal_spans(root, args.days)
    if not runs:
        print(f"журналов за {args.days} дн. нет")
        return 1
    gap = {}
    totals = {}
    for name, entries in runs.items():
        span = (entries[-1][0] - entries[0][0]).total_seconds() / 3600
        totals[name] = (span, len(entries))
        for (t1, tag1, _), (t2, _, _) in zip(entries, entries[1:]):
            h = (t2 - t1).total_seconds() / 3600
            if h > args.max_gap:
                h = args.max_gap
            gap[tag1] = gap.get(tag1, 0.0) + h
    print(f"== время между событиями журнала, {args.days} дн. (час) ==")
    for tag, h in sorted(gap.items(), key=lambda kv: -kv[1]):
        print(f"{tag:14} {h:8.1f}")
    print(f"\n== прогоны ==")
    for name, (span, n) in sorted(totals.items(), key=lambda kv: -kv[1][0]):
        print(f"{name:34} {span:7.1f} ч · событий {n}")
    tok = token_usage(args.days)
    if tok:
        print(f"\n== токены по проектам, {args.days} дн. ==")
        total = 0
        for proj, v in sorted(tok.items(), key=lambda kv: -kv[1]["out"])[: args.top]:
            total += v["out"]
            print(
                f"{proj[-34:]:34} out {v['out']:>9}  cache_w {v['cw']:>10}  cache_r {v['cr']:>12}"
            )
        print(f"{'ИТОГО output':34} {total:>13}")
    return 0


def token_usage(days):
    base = Path.home() / ".claude" / "projects"
    if not base.is_dir():
        return {}
    cutoff = time.time() - days * 86400
    out = {}
    for proj in base.iterdir():
        if not proj.is_dir():
            continue
        agg = {"out": 0, "cw": 0, "cr": 0}
        hit = False
        for f in proj.glob("*.jsonl"):
            try:
                if f.stat().st_mtime < cutoff:
                    continue
            except OSError:
                continue
            hit = True
            try:
                fh = f.open(encoding="utf-8", errors="replace")
            except OSError:
                continue
            with fh:
                for line in fh:
                    if '"usage"' not in line:
                        continue
                    try:
                        u = (json.loads(line).get("message") or {}).get("usage") or {}
                    except json.JSONDecodeError:
                        continue
                    agg["out"] += u.get("output_tokens", 0) or 0
                    agg["cw"] += u.get("cache_creation_input_tokens", 0) or 0
                    agg["cr"] += u.get("cache_read_input_tokens", 0) or 0
        if hit and agg["out"]:
            out[proj.name] = agg
    return out


HEX_COLOR = re.compile(r"Color\(0x[0-9A-Fa-f]{6,8}\)")
DOMAIN_BAN = re.compile(r"^import (android|androidx|com\.google\.firebase)\b")
SRC = "app/src/main/java/app/tessera/"
UI_PKG = SRC + "ui/"
DOMAIN_PKG = SRC + "domain/"
HUNK = re.compile(r"^@@ -\d+(?:,\d+)? \+(\d+)(?:,(\d+))? @@")
GUARDED = (
    ("app/src/main/java/app/tessera/data/local/", "схема Room"),
    ("app/schemas/", "схема Room"),
    ("firestore.rules", "правила Firestore"),
    ("gradle/libs.versions.toml", "зависимости"),
    ("app/build.gradle.kts", "сборка"),
    ("build.gradle.kts", "сборка"),
    ("app/src/main/AndroidManifest.xml", "манифест"),
    ("app/src/main/java/app/tessera/core/ui/", "общий компонент Tessera*"),
)


def added_lines(root, base):
    out = []
    for args in (["diff", "-U0", f"{base}...HEAD"], ["diff", "-U0"]):
        text = git(["-C", str(root)] + args)
        rel, lineno = None, 0
        for line in text.splitlines():
            if line.startswith("+++ b/"):
                rel = line[6:]
                continue
            m = HUNK.match(line)
            if m:
                lineno = int(m.group(1))
                continue
            if line.startswith("+") and not line.startswith("+++"):
                if rel and rel.endswith(".kt"):
                    out.append((rel, lineno, line[1:]))
                lineno += 1
    return out


def cmd_scan(args, root, d):
    root = Path(args.root) if args.root else work_root()
    if args.all:
        rows = []
        for p in sorted(root.glob(SRC + "**/*.kt")):
            rel = str(p.relative_to(root))
            for n, line in enumerate(p.read_text(encoding="utf-8", errors="replace").splitlines(), 1):
                rows.append((rel, n, line))
    else:
        rows = added_lines(root, args.base)
    findings = []
    seen = set()
    for rel, n, line in rows:
        s = line.strip()
        if s.startswith("//") or s.startswith("*"):
            continue
        if rel.startswith(UI_PKG) and HEX_COLOR.search(line):
            findings.append((f"{rel}:{n}", "гейт 2", "блокер", "Color(0x…) в app.tessera.ui — только colorScheme"))
        if rel.startswith(DOMAIN_PKG) and DOMAIN_BAN.match(s):
            findings.append((f"{rel}:{n}", "гейт 1", "блокер", f"домен тянет платформу: {s}"))
        seen.add(rel)
    if not findings:
        print(f"scan: чисто, файлов {len(seen)}")
        return 0
    for where, gate, sev, what in findings:
        print(f"{where} · {gate} · {sev} · {what}")
    return 2


def cmd_deliver_check(args, root, d):
    wt = Path(args.root) if args.root else work_root()
    items = board_items(d)
    item = items.get(args.slug)
    if not item:
        sys.exit(f"нет карточки {args.slug}")
    stop = []
    if item.get("deliver") != "auto":
        stop.append("карточка deliver=manual")
    names = set()
    for a in (["diff", "--name-only", f"{args.base}...HEAD"], ["diff", "--name-only"], ["diff", "--name-only", "--cached"]):
        names |= {n for n in git(["-C", str(wt)] + a).splitlines() if n.strip()}
    for rel in sorted(names):
        for prefix, why in GUARDED:
            if rel == prefix or rel.startswith(prefix):
                stop.append(f"{rel} — {why}: только по решению пользователя")
                break
    main = root
    branch = git(["-C", str(main), "rev-parse", "--abbrev-ref", "HEAD"])
    if branch != args.into:
        stop.append(f"основной чекаут на ветке {branch}, а не {args.into}")
    if git(["-C", str(main), "status", "--porcelain"]):
        stop.append("в основном чекауте есть несохранённые правки")
    if stop:
        print("слияние нельзя:")
        for s in stop:
            print(f"- {s}")
        return 2
    print(f"можно: merge --no-ff feature/{args.slug} в {args.into} (чекаут {main}); пуша нет")
    return 0


def cmd_selftest(args, root, d):
    import tempfile

    with tempfile.TemporaryDirectory() as tmp:
        t = Path(tmp)
        (t / ".claude" / "local" / "factory").mkdir(parents=True)
        (t / ".git").mkdir()
        dd = t / ".claude" / "local" / "factory"

        ns = argparse.Namespace(
            slug="a", epic="E", title="T", size="s", risk="low", deliver="auto", note=""
        )
        cmd_add(ns, t, dd)
        items = board_items(dd)
        assert items["a"]["stage"] == "new", items
        cmd_move(argparse.Namespace(slug="a", stage="build", note="", deliver=None, worktree=None), t, dd)
        assert board_items(dd)["a"]["stage"] == "build"
        assert board_items(dd)["a"]["epic"] == "E"

        ns2 = argparse.Namespace(
            slug="b", epic="E", title="T2", size="m", risk="normal", deliver="manual", note=""
        )
        cmd_add(ns2, t, dd)
        assert cmd_next(argparse.Namespace(force=False), t, dd) == 1, "занято -> next молчит"
        cmd_move(argparse.Namespace(slug="a", stage="done", note="", deliver=None, worktree=None), t, dd)
        assert cmd_next(argparse.Namespace(force=False), t, dd) == 0

        cmd_ask(
            argparse.Namespace(slug="b", q="цвет?", default="как в макете", hours=0, blocking=False),
            t,
            dd,
        )
        qid = next(iter(inbox_items(dd)))
        assert cmd_inbox(argparse.Namespace(due=True), t, dd) == 0, "просроченный дефолт виден"
        cmd_answer(argparse.Namespace(qid=qid, text=None, apply_default=True), t, dd)
        assert inbox_items(dd)[qid]["state"] == "answered"
        assert cmd_inbox(argparse.Namespace(due=True), t, dd) == 1, "отвеченный ушёл"

        cmd_ask(
            argparse.Namespace(slug="b", q="удалить базу?", default=None, hours=0, blocking=True),
            t,
            dd,
        )
        bid = [q for q in inbox_items(dd) if q != qid][0]
        try:
            cmd_answer(argparse.Namespace(qid=bid, text=None, apply_default=True), t, dd)
            raise AssertionError("блокирующий вопрос не должен закрываться дефолтом")
        except SystemExit:
            pass

        src = t / SRC / "ui" / "X.kt"
        src.parent.mkdir(parents=True)
        src.write_text("val c = Color(0xFF00FF00)\n", encoding="utf-8")
        dom = t / SRC / "domain" / "Y.kt"
        dom.parent.mkdir(parents=True)
        dom.write_text("import androidx.room.Entity\nimport android.net.Uri\n", encoding="utf-8")
        ok = t / SRC / "core" / "ui" / "theme" / "Theme.kt"
        ok.parent.mkdir(parents=True)
        ok.write_text("val brand = Color(0xFF112233)\n", encoding="utf-8")
        rc = cmd_scan(argparse.Namespace(root=str(t), base="HEAD", all=True), t, dd)
        assert rc == 2, "scan должен найти нарушения в ui и domain"
        ok2 = t / SRC / "core" / "ui" / "tessera" / "Btn.kt"
        ok2.parent.mkdir(parents=True)
        ok2.write_text("val x = 1\n", encoding="utf-8")
        src.unlink()
        dom.write_text("import app.tessera.domain.model.NoteId\n", encoding="utf-8")
        assert cmd_scan(argparse.Namespace(root=str(t), base="HEAD", all=True), t, dd) == 0, (
            "hex в core/ui/theme и чистый домен — не находки"
        )

        wt = t / "wt"
        wt.mkdir()
        subprocess.run(["git", "init", "-q", "-b", "master", str(wt)], check=True)
        (wt / "firestore.rules").write_text("x\n", encoding="utf-8")
        subprocess.run(["git", "-C", str(wt), "add", "firestore.rules"], check=True)
        dcns = argparse.Namespace(slug="b", base="master", into="master", root=str(wt))
        assert cmd_deliver_check(dcns, wt, dd) == 2, "manual + firestore.rules -> нельзя"
        append(dd / "board.jsonl", {"slug": "b", "deliver": "auto"})
        assert cmd_deliver_check(dcns, wt, dd) == 2, "firestore.rules запрещён и для auto"
    print("selftest ok")
    return 0


def main():
    root = repo_root()
    d = store(root)
    ap = argparse.ArgumentParser(prog="factory")
    sub = ap.add_subparsers(dest="cmd", required=True)

    a = sub.add_parser("add")
    a.add_argument("--epic", required=True)
    a.add_argument("--slug", required=True)
    a.add_argument("--title", required=True)
    a.add_argument("--size", default="m")
    a.add_argument("--risk", default="normal")
    a.add_argument("--deliver", default="manual")
    a.add_argument("--note", default="")
    a.set_defaults(fn=cmd_add)

    m = sub.add_parser("move")
    m.add_argument("slug")
    m.add_argument("stage")
    m.add_argument("--note", default="")
    m.add_argument("--deliver", default=None)
    m.add_argument("--worktree", default=None)
    m.set_defaults(fn=cmd_move)

    l = sub.add_parser("list")
    l.add_argument("--epic", default=None)
    l.add_argument("--stage", default=None)
    l.set_defaults(fn=cmd_list)

    n = sub.add_parser("next")
    n.add_argument("--force", action="store_true")
    n.set_defaults(fn=cmd_next)

    q = sub.add_parser("ask")
    q.add_argument("--slug", default="-")
    q.add_argument("--q", required=True)
    q.add_argument("--default", default=None)
    q.add_argument("--hours", type=float, default=24)
    q.add_argument("--blocking", action="store_true")
    q.set_defaults(fn=cmd_ask)

    i = sub.add_parser("inbox")
    i.add_argument("--due", action="store_true")
    i.set_defaults(fn=cmd_inbox)

    an = sub.add_parser("answer")
    an.add_argument("qid")
    an.add_argument("text", nargs="?", default=None)
    an.add_argument("--apply-default", action="store_true", dest="apply_default")
    an.set_defaults(fn=cmd_answer)

    t = sub.add_parser("tick")
    t.add_argument("--cwd", default=None)
    t.set_defaults(fn=cmd_tick)

    s = sub.add_parser("stats")
    s.add_argument("--days", type=int, default=30)
    s.add_argument("--max-gap", type=float, default=4.0, dest="max_gap")
    s.add_argument("--top", type=int, default=12)
    s.set_defaults(fn=cmd_stats)

    sc = sub.add_parser("scan")
    sc.add_argument("--base", default="master")
    sc.add_argument("--all", action="store_true")
    sc.add_argument("--root", default=None)
    sc.set_defaults(fn=cmd_scan)

    dc = sub.add_parser("deliver-check")
    dc.add_argument("slug")
    dc.add_argument("--base", default="master")
    dc.add_argument("--into", default="master")
    dc.add_argument("--root", default=None)
    dc.set_defaults(fn=cmd_deliver_check)

    st = sub.add_parser("selftest")
    st.set_defaults(fn=cmd_selftest)

    args = ap.parse_args()
    sys.exit(args.fn(args, root, d) or 0)


if __name__ == "__main__":
    main()
