# AION Android — 0.9.1

Destino principal: APK Android, no instalador Windows. Android API 26+ (Android 8), objetivo API 35; CPU, sin librerías nativas ni permisos de red. Fase 10 móvil iniciada, no finalizada. No se ha compilado ni instalado todavía: el entorno local carece de Android SDK y Gradle. JDK disponible para la prueba del núcleo Java. Android Studio o un runner con SDK 35, AGP 8.7.3, Gradle 8.9 y JDK 17 pueden intentar `gradle -p android :app:assembleDebug`; resultado esperado si compila: `android/app/build/outputs/apk/debug/app-debug.apk`. No se incluye wrapper ni APK. Ver https://developer.android.com/build/releases/agp-8-7-0-release-notes.

## Qué se ejecuta en el teléfono

Launcher nativo Java, selección de archivos Android, diagnóstico de CPU/heap, importación de vector de 256 características, lectura acotada de imágenes locales (promedio RGB), inferencia Actor-Critic auxiliar FP32 (34.628 parámetros), almacenamiento privado del último resultado. El modelo se importa manualmente, no hay pesos entrenados incluidos. La imagen se examina por separado; no se convierte al vector de Fase 3. No hay permisos de red, capturas continuas, overlays, accesibilidad ni ejecución de acciones. La actividad no ha sido probada en Android. El núcleo Java Policy se prueba con JDK 21 compilando para Java 17.

Exportar desde el núcleo de investigación con `python -m aion.mobile_export policy.aion --diagnostic` (pesos iniciales) o `python -m aion.mobile_export policy.aion --checkpoint-dir data/learning/weights` (checkpoint propio). Copiar archivo al teléfono, importar desde la app y pulsar iniciar. El formato AIN1 incluye versión 1, 34.628 floats little-endian y SHA-256 de cabecera y pesos; 138.552 bytes. Detecta corrupción, no autentica procedencia. El vector importado debe corresponder a la representación y al significado de alternativas del checkpoint; no se certifica automáticamente. Los logits son abstractos y nunca se convierten en controles de un juego. Los checkpoints se exportan desde Python; Android no ejecuta el entrenador.

## Estado de la migración

| Fase | Android |
|---|---|
| 1 | Launcher y diagnóstico básicos; bus, SQLite completo, registro y gestión de recursos Python pendientes de port |
| 2 | 824 expertos conservados en Python; inferencia selectiva móvil pendiente |
| 3 | Lectura local RGB básica; OCR, detección, seguimiento y codificador de 256 pendientes de port |
| 4 | 160 evaluadores conservados; ejecución nativa pendiente |
| 5 | Último diagnóstico persistido; ocho memorias y filtro probabilístico pendientes |
| 6 | Razonamiento y planificación conservados; port móvil pendiente |
| 7 | Evaluador MOBA conservado; port móvil pendiente |
| 8 | Inferencia Actor-Critic con LoRA portada, replay, entrenamiento y actualización pendientes |
| 9 | 34 redes de fusión conservadas; exportación y ejecución nativa pendientes |
| 10 | Proyecto Android iniciado; compilación, pruebas en dispositivo, optimización y APK pendientes |

Las 858 estructuras y 52.789.247.311 parámetros lógicos se mantienen. No son simultáneamente residentes ni entrenados. FP32 completo ~211,16 GB, FP16 ~105,58 GB, INT4 ideal ~26,39 GB. Se necesita perfil selectivo/compacto para teléfono, con cuantización real validada, modelos móviles y presupuesto de memoria. No se ha reducido ni sustituido silenciosamente la arquitectura original. El código Python sigue como núcleo de investigación/exportación independiente de Android. La app no requiere PC conectado para inferencia tras importar el modelo. Para funcionamiento completamente autónomo en el móvil quedan pendientes el entrenamiento local, memoria, percepción, razonamiento y agentes. No se afirma que sea una IA jugable. Todas las tareas anteriores siguen vigentes.

## Actualización 0.10.0

La versión posterior agrega un laboratorio de aprendizaje local independiente y una configuración de GitHub Actions. Véase [informe Fase 10](phase10/README.md) para el estado actual; las cifras y pasos anteriores corresponden a 0.9.1.

## 0.43.2 — continuous joystick intent
A joystick decision persists across observation/decision cycles and is renewed by the policy, not ended by a fixed movement timer. During a compatible basic attack, first skill or purchase/upgrade the native continued joystick stroke and a second touch can run concurrently; the policy may stop or change direction at any observation. A brief absence of a new action can be bridged only when a fresh HUD, a positive terrain corridor and tower/combat checks permit the previous direction. Close-range overshoot, outward edge movement, blocked terrain, low HP, danger, recall, dash, ultimate, stale screenshots and loss of focus are stop/replan conditions. Devices that reject Android continued strokes use concurrent two-finger finite gestures where possible; that fallback cannot guarantee an uninterrupted physical contact. JVM tests verify the persistent intent and stop/replan conditions, not actual device touch delivery.

## 0.43.3 — map and local terrain recovery
The minimap still uses visual color/geometry evidence rather than a trained semantic map. It now retries a bounded set of alternate top-left HUD viewports after missed self detections and retains the successful layout; a layout transition does not produce a confirmed self sample. The 18×18 map grid and 16 short-range terrain corridors are still separate. A confirmed hero, joystick, attack and local terrain allow the battle pipeline to bypass slow lobby OCR even if the minimap is temporarily unavailable. When no target/route exists, positive local corridors provide a conservative recovery choice, with immediate replanning on blocked terrain and tower/health/focus vetoes. The session status reports observed map cells and passable/evaluated corridors. Pixel fixtures and decision probes cover these conditions; they do not establish semantic recognition accuracy or real A21s navigation.
