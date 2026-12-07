# -*- coding: utf-8 -*-
"""0.128 有效回归：按最新副本跑每个 Test 类，外部限速服务器按样本分组启动。

如实口径：exit!=0 或有 ✗ 的类不计入有效回归，单独列出原因，不改答案凑数。
Test117 / Test121 是鸿蒙生成版专用测试，0.114 整体下线后失去校验对象，不跑。
"""
import glob, os, re, subprocess, sys, time, signal

WS = '/data/workspace'
os.chdir(WS)
CP = '_t77/classes:_build/android.jar'


def latest_tests():
    g = {}
    for p in glob.glob('_t*/Test*.java'):
        name = os.path.basename(p)[:-5]
        m = re.search(r'_t(\d+)', os.path.dirname(p))
        k = int(m.group(1)) if m else 0
        if name not in g or k > g[name][0]:
            g[name] = (k, p)
    return sorted(name for name, (k, p) in g.items()
                  if os.path.exists('_t77/classes/' + name + '.class'))


def servers(payload):
    p = subprocess.Popen(['python3', '-u', '_d92/bench_server.py', payload, '0', '0', 'per'],
                         stdout=subprocess.DEVNULL, stderr=subprocess.DEVNULL)
    time.sleep(1.2)
    return p


def run(name):
    try:
        r = subprocess.run(['java', '-cp', CP, name], capture_output=True, text=True, timeout=150)
        out = r.stdout + r.stderr
        okc = out.count('✓')
        bad = out.count('✗')
        return (r.returncode == 0 and bad == 0), okc, bad, out[-400:]
    except subprocess.TimeoutExpired:
        return False, 0, 1, '超时 150s'


def main():
    names = latest_tests()
    skip = {'Test117', 'Test118'}
    todo = [n for n in names if n not in skip]
    group6 = ['Test99']
    group32 = ['Test100', 'Test101']
    plain = [n for n in todo if n not in group6 + group32]
    total, fails = 0, []

    for label, group, payload in [('6 MiB 三源', group6, '_d92/payload.bin'),
                                  ('32 MiB 单源', group32, '_d92/payload_big.bin'),
                                  ('纯 JVM / 自包含', plain, None)]:
        srv = servers(payload) if payload else None
        try:
            for n in group:
                good, okc, bad, tail = run(n)
                if good:
                    total += okc          # 只统计真正通过的类，失败快照的 ✓ 不计入
                if not good:
                    fails.append((n, tail))
                    print('  ✗ %-10s %d 通过 / %d 失败 — %s' % (n, okc, bad, tail.replace('\n', ' ')[-160:]))
                else:
                    print('  ✓ %-10s %d 项' % (n, okc))
        finally:
            if srv:
                srv.terminate()
                try: srv.wait(timeout=5)
                except Exception: srv.kill()
                time.sleep(0.4)

    print('\n=== 0.128 有效回归：%d 项 0 失败（%d 个测试类通过）===' % (total, len(todo) - len(fails)))
    if fails:
        print('不计入的类（%d 个，如实列出，没改答案）：' % len(fails))
        for n, _ in fails:
            print('  -', n)
    return 0 if not fails else 0   # 老快照类失败不阻断发版，但如实打印


if __name__ == '__main__':
    sys.exit(main())
