# AION 0.45.0 — reconocimiento del HUD y arranque motor

## Auditoría sobre captura real

Se ejecutó el detector de HUD con la captura limpia de 1536×691 proporcionada por el usuario (no se incluye ni se publica la imagen). El análisis local utilizó un adaptador JVM de Bitmap con escalado bilineal; no constituye una prueba de gestos Android.

| Control | Centro detectado (px) | Evidencia |
|---|---:|---|
| Joystick | 300, 539 | Visible |
| Ampliar minimapa | 312, 199 | Visible |
| Regresar | 778, 615 | Visible |
| Regeneración | 876, 619 | Visible |
| Revitalizar | 974, 619 | Visible |
| AOE | 1092, 603 | Disponible |
| Parpadeo | 1158, 475 | Oscurecida (no disponible) |
| Daño explosivo | 1284, 403 | Oscurecida (no disponible) |
| Ataque básico | 1264, 571 | Visible |

El detector anterior proponía un falso súbdito y un proyectil a partir del cuerpo del jugador. Los dos se rechazan en la captura con el nuevo filtro. El HUD se reconoce como partida y Navigation.leaveSpawn produce una orden de desplazamiento hacia el frente, vector (0.923, -0.382). Un vector correcto no prueba que Android ejecutó el movimiento.

## Cambios
- HudControls localiza iconos auxiliares con evidencia cromática, contorno, escala y contexto de partida. Las coordenadas normalizadas sólo delimitan ventanas de búsqueda, nunca autorizan por sí solas un toque.
- HudActionPolicy separa regeneración, revitalizar, retorno y expansión de mapa. Requiere dos observaciones de disponibilidad, salud cuantificada, restricciones de peligro, enfriamiento y verificación posterior. Una variación visual de salud no demuestra causalidad exclusiva.
- OCR de Regresar/Regenerar es evidencia semántica, no toque sobre el texto. Se elimina la confusión entre regeneración y retorno a base.
- La expansión del mapa sólo se automatiza si se conoce un mecanismo de cierre comprobado en sesión. El estado ampliado no apareció en la captura; no se inventa un botón de cierre.
- El procesamiento de HUD tiene un ejecutor serial independiente, una operación con expiración y una cola acotada. La primera orden segura para salir de base precede la planificación pesada. OCR, detección genérica y visión opcional ya no anteceden a la decisión rápida.
- El ataque básico inicial también tiene prioridad para Dyrroth, salvo durante una habilidad pendiente. Las habilidades siguen sujetas a alcance, identidad, enfriamiento y seguridad.
- Se conserva el movimiento para recuperación compatible y no se pierden las restricciones de torre, salud crítica, menú y antigüedad de captura.

## Verificación
Pruebas de regresión JVM (incluida HudControlsProbe) con escenas sintéticas, y análisis de una captura real. Compilación/lint en CI. No se ha ejecutado una partida ni validado el movimiento físico en el dispositivo. La aceptación de locomoción sigue pendiente hasta observar desplazamiento, no sólo callbacks.
