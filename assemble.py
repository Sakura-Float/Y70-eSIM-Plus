import zipfile, os

BASE = 'build/base.apk'
DEX = 'build/dex/classes.dex'
OUT = 'build/unsigned.apk'

ENTRY = 'com.euiccfix.HookModule'

# 纯 legacy 模块元数据：不写 META-INF/xposed/java_init.list，
# 否则 LSPosed 会判定为 modern 模块，改从 module.prop 的 minApiVersion 解析，
# 并在缺失时抛 NPE，导致 scope.list 读不到、推荐作用域为空。
MODPROP = (
    "id=com.euiccfix\n"
    "name=Y70 eSIM+\n"
    "version=v12.2\n"
    "versionCode=122\n"
    "description=适配 Android 17：剥离 metadata 私有扩展块 + 放开地区 MCC 判定\n"
    "minApiVersion=93\n"
    "targetApiVersion=93\n"
    "staticScope=false\n"
)

EXTRA = {
    'classes.dex': open(DEX, 'rb').read(),
    # 无尾部换行
    'assets/xposed_init': ENTRY.encode('utf-8'),
    'META-INF/xposed/scope.list': b'com.motorola.euiccmoto\n',
    'META-INF/xposed/module.prop': MODPROP.encode('utf-8'),
}

if os.path.exists(OUT):
    os.remove(OUT)

zin = zipfile.ZipFile(BASE, 'r')
zout = zipfile.ZipFile(OUT, 'w', zipfile.ZIP_DEFLATED)
names = []
for info in zin.infolist():
    names.append(info.filename)
    zi = zipfile.ZipInfo(info.filename, date_time=(2026, 12, 10, 2, 0, 0))
    zi.compress_type = info.compress_type
    zi.create_system = 0
    zout.writestr(zi, zin.read(info.filename))
for name, data in EXTRA.items():
    zi = zipfile.ZipInfo(name, date_time=(2026, 12, 10, 2, 0, 0))
    zi.compress_type = zipfile.ZIP_DEFLATED
    zi.create_system = 0
    zout.writestr(zi, data)
zout.close()
zin.close()
print('entries:', names + list(EXTRA.keys()))
print('size:', os.path.getsize(OUT))
