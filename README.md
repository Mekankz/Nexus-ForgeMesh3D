# ForgeMesh 3D — Android Studio Projesi

## Gemini API Anahtari Nereye Eklenir?
Dosya: `app/src/main/java/com/forgemesh/studio/core/GeminiConfig.kt`

```kotlin
// =========================================================================
// GEMINI API KEY BURAYA EKLENECEK
// =========================================================================
const val GEMINI_API_KEY: String = "BURAYA_GEMINI_API_KEY_YAZ"
```

Ucretsiz anahtari Google AI Studio (`aistudio.google.com`) uzerinden alip bu satira yazabilirsiniz veya uygulama acildiktan sonra **AI** sekmesindeki **Gemini API Anahtari** alanindan kaydedebilirsiniz.

## Ozellikler
- OpenGL ES 3.0 gercek zamanli 3D sahne (artikule lathed/capsule/ellipsoid organik model; basit kare/kup kullanilmaz).
- Gemini 2.5 Flash REST istemcisi ile metin komutundan cok parcali mesh, kemik hiyerarsisi ve animasyon uretimi.
- Sculpt fircalari: `INFLATE`, `SMOOTH`, `PINCH`, `TWIST`, `NOISE`.
- Hiyerarsik iskelet sistemi: kemik ekleme, secme, X/Y/Z aci kontrolu ve gercek zamanli animasyon.
- Canli betik (kod) motoru: `color`, `metallic`, `roughness`, `move`, `rotate`, `scale`, `animate`, `sculpt`, `clear_anim`.
- Renk paleti ve cihaz galerisinden PNG/JPG doku (texture) giydirme.
- Dosya eklenti mimarisi: `.glb`, `.gltf`, `.glds`, `.obj`, `.obb` ve `.zip` iceri aktarma (Zip-Slip korumali); `.glb`, `.obj`, `.zip` disari aktarma.

## Android Studio Ile Acma
1. Zip dosyasini bir klasore cikartin.
2. Android Studio -> **Open** secip `ForgeMesh3D` klasorunu secin.
3. Gradle Sync tamamlandiktan sonra API 26+ destekli bir cihazda veya OpenGL ES 3.0 destekli emulatorde calistirin.
