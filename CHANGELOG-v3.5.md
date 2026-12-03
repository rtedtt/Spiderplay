# SpiderPlay v3.5 — Final Edition (ملف التغييرات)

## ملفات جديدة
- spiderplay-release.jks  → مفتاح التوقيع الدائم (alias: spiderplay / pass: SpiderPlay@2026)
- ThemeEngine.kt          → 4 ثيمات بتخطيطات مختلفة + ألوان التمييز + توفير البطارية + Haptic
- MediaTools.kt           → LRC/SRT/VTT، قص الصوت، استخراج الصوت، نغمة، لقطة، فاحص، إعادة تسمية/حذف، مسح عميق، هز، فصل السماعة
- SpiderWidget.kt         → الويدجت + PlayerHolder (مشغل واحد) + PlaybackService (إشعار/خلفية)
- ToolDialogs.kt          → العلامات، المسارات، تنسيق الترجمة، قائمة التالي، قاطع النغمات، محرر الوسوم، الفاحص، المنظف
- LibraryScreen.kt        → شاشة المكتبة (4 تخطيطات)
- res/xml/shortcuts.xml, res/xml/spider_widget_info.xml, res/layout/widget_spiderplay.xml,
  res/layout/player_texture_view.xml, res/values/strings.xml, res/drawable/widget_*.xml

## ملفات معدلة
- .github/workflows/build.yml → بناء Release موقّع بالمفتاح الدائم
- app/build.gradle.kts        → signingConfigs + versionCode 35 + guava
- AndroidManifest.xml         → الصلاحيات، SpiderApp، الخدمة، الويدجت، الاختصارات، configChanges
- MediaRepository.kt          → Coil singleton، قوائم، إحصائيات، علامات، نسخ احتياطي، شجرة، منظف
- GlassComponents.kt          → GlassCard بتصميم لكل ثيم، بحث صوتي، Visualizer، Splash، الإعدادات
- PlayerScreens.kt            → مشغل الفيديو/الصوت/القيادة/الكلمات
- MainActivity.kt             → ربط كل شيء + BackHandler
