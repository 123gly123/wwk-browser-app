#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""不依赖 Gradle / Android Studio，在纯 Linux 沙箱里手工产出可安装的 APK。
用法: python3 build.py [输出APK路径]

关键点：签名材料由构建环境本地提供，只生成一次、以后永远复用，
       所以同一包名反复构建 / 覆盖安装不会出现「应用签名不一致」。
       私钥与证书文件都不进入 APK、官网或源码包；公开文档不写具体存放路径。
"""
import os, sys, glob, zipfile, subprocess, shutil

B   = "/data/workspace/_build"
APP = "/data/workspace/app"
OUT = sys.argv[1] if len(sys.argv) > 1 else "/data/workspace/万维局浏览器.apk"

AAPT2   = os.path.join(B, "aapt2")
ANDROID = os.path.join(B, "android.jar")
ECJ     = os.path.join(B, "ecj.jar")
R8      = os.path.join(B, "r8.jar")
APKSIG  = os.path.join(B, "apksig.jar")
WORK    = os.path.join(B, "work")
# 签名材料默认放本地构建目录；可用环境变量指向构建机上的私有位置。
# 这两份文件只在签名时读取，绝不复制到任何交付物。
KEYDIR  = os.environ.get("WWJ_KEY_DIR") or os.path.join(B, "keystore")

def run(args, must=True):
    r = subprocess.run(args, capture_output=True, text=True)
    if r.returncode != 0 and must:
        print("!! 命令失败:", " ".join(args[:7]), "\n", (r.stdout + r.stderr)[:4000])
        sys.exit(1)
    return r

def ensure_keystore():
    """证书只生成一次；后续所有版本共用同一把，覆盖安装不再报签名冲突。
    私钥只在本函数内读取用于签名，不会出现在输出 APK 之外的地方。"""
    os.makedirs(KEYDIR, exist_ok=True)
    key = os.path.join(KEYDIR, "key.pem")
    crt = os.path.join(KEYDIR, "cert.pem")
    if not os.path.exists(crt):
        run(["openssl", "req", "-x509", "-newkey", "rsa:2048", "-nodes",
             "-keyout", key, "-out", crt, "-days", "7300",
             "-subj", "/C=CN/O=WanWeiJu/CN=WanWeiJu Browser"])
        print("  首次生成固定签名证书 ->", KEYDIR)
    else:
        print("  复用固定签名证书 ->", crt)
    fp = run(["openssl", "x509", "-in", crt, "-noout", "-fingerprint", "-sha256"]).stdout.strip()
    print("  证书指纹:", fp)
    return key, crt

def main():
    shutil.rmtree(WORK, ignore_errors=True)
    for d in ["classes", "dex", "rescomp", "sigclasses"]:
        os.makedirs(os.path.join(WORK, d), exist_ok=True)

    print("[1/7] 编译资源 ...")
    res_dir = os.path.join(APP, "res")
    flata = []
    if os.path.isdir(res_dir):
        run([AAPT2, "compile", "--dir", res_dir, "-o", os.path.join(WORK, "rescomp", "res.zip")])
        flata.append(os.path.join(WORK, "rescomp", "res.zip"))

    print("[2/7] 链接 AndroidManifest.xml + resources.arsc ...")
    base_apk = os.path.join(WORK, "base.apk")
    link_cmd = [AAPT2, "link", "-o", base_apk, "-I", ANDROID,
         "--manifest", os.path.join(APP, "AndroidManifest.xml"),
         "--min-sdk-version", "16", "--target-sdk-version", "27",
         "--auto-add-overlay"]
    assets_dir = os.path.join(APP, "assets")
    if os.path.isdir(assets_dir):
        link_cmd += ["-A", assets_dir]   # 0.36：内置 ECDICT 词库等 assets
    run(link_cmd + flata)

    print("[3/7] 编译 Java 源码 (ecj) ...")
    srcs = glob.glob(os.path.join(APP, "java", "**", "*.java"), recursive=True)
    if not srcs: sys.exit("没有找到 Java 源码")
    run(["java", "-jar", ECJ, "-source", "1.8", "-target", "1.8",
         "-encoding", "UTF-8", "-nowarn", "-cp", ANDROID,
         "-d", os.path.join(WORK, "classes")] + srcs)

    print("[4/7] class -> dex (D8) ...")
    classes_jar = os.path.join(WORK, "classes.jar")
    with zipfile.ZipFile(classes_jar, "w", zipfile.ZIP_DEFLATED) as z:
        root = os.path.join(WORK, "classes")
        for dp, _, fs in os.walk(root):
            for f in fs:
                if f.endswith(".class"):
                    p = os.path.join(dp, f)
                    z.write(p, os.path.relpath(p, root))
    run(["java", "-cp", R8, "com.android.tools.r8.D8",
         "--lib", ANDROID, "--min-api", "16",
         "--output", os.path.join(WORK, "dex"), classes_jar])
    dex_path = os.path.join(WORK, "dex", "classes.dex")
    if not os.path.exists(dex_path): sys.exit("D8 未产出 classes.dex")

    print("[5/7] 合并 classes.dex，产出未签名包 ...")
    with zipfile.ZipFile(base_apk, "a", zipfile.ZIP_DEFLATED) as z:
        z.write(dex_path, "classes.dex")
    unsigned = os.path.join(WORK, "unsigned.apk")
    shutil.copyfile(base_apk, unsigned)

    print("[6/7] 编译签名工具 ...")
    run(["java", "-jar", ECJ, "-source", "1.8", "-target", "1.8",
         "-encoding", "UTF-8", "-nowarn", "-cp", APKSIG,
         "-d", os.path.join(WORK, "sigclasses"), os.path.join(B, "Signer.java")])

    print("[7/7] V1 + V2 + V3 全签名并校验 ...")
    key, crt = ensure_keystore()
    r = run(["java", "-cp", APKSIG + ":" + os.path.join(WORK, "sigclasses"), "Signer",
             unsigned, OUT, key, crt, "16"])
    print(r.stdout.strip())
    data = open(OUT, "rb").read()
    print("APK Sig Block 魔数:", "存在 ✅" if b"APK Sig Block 42" in data else "缺失 ❌")
    with zipfile.ZipFile(OUT) as z:
        print("V1 签名文件:", [n for n in z.namelist()
              if n.startswith("META-INF/") and (n.endswith(".SF") or n.endswith(".RSA") or n.endswith("MANIFEST.MF"))])
    print("完成 ->", OUT, f"({os.path.getsize(OUT)/1024:.1f} KiB)")

if __name__ == "__main__":
    main()
