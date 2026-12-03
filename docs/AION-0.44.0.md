# AION 0.44.0 — primera etapa CALS (locomoción y combate)

Base: a96eef8 (0.43.8), rama aion-stabilization-0431. Se comprobaron también los commits f040b55 (0.33) y c005ffa (0.36). Se conserva su arquitectura de continuación de contacto, pero ambas versiones antiguas finalizaban la segunda parte del gesto con willContinue=false; no conviene restaurar esa regresión.

## Auditoría basada en el código

| Evidencia | Corrección |
|---|---|
| AgentService.finished programaba observe solamente después del callback del gesto; captura y procesamiento empezaban al finalizar el intervalo. | Se anticipa una captura al final de un segmento exclusivamente motor. Un ticket separado del watchdog de gestos evita invalidar sus callbacks. Se consume una sola imagen reciente (máximo 350 ms) o se vuelve a captura normal. Se respeta el intervalo existente de 350 ms entre solicitudes. |
| La segunda llamada a engage(null,...) descartaba una acción ofensiva ya elegida por micro/macro. | Se conserva una habilidad elegida y disponible; los filtros de alcance, equipo, peligro y frescura continúan siendo obligatorios. |
| La persecución recibía la velocidad del objetivo pero usaba solamente la posición instantánea. | Anticipación limitada a 220 ms y a un tercio de la distancia observada; únicamente para un rival visible con seguimiento confiable. No se habilitan ataques contra predicciones. |
| La navegación escogía un desvío pero pursuit volvía a suavizar hacia el obstáculo. | El desvío tiene prioridad; se verifica la dirección resultante contra el peligro de torre antes de tocar. |
| El seguimiento con preferencia por identidad estaba limitado al héroe Dyrroth. | Selección estable por identidad para todos los héroes; se mantienen los vetos de ambigüedad y equipo. |
| Un callback completado no es evidencia de desplazamiento. | MotionTrace distingue ticket, estado motor, vencimiento, callbacks y desplazamiento observado en minimapa. Una posición faltante/salto grande no se considera éxito. |

## Componentes existentes mantenidos

- Continuación real de joystick y modo compatible de pulsaciones largas cuando la plataforma rechaza continuaciones; no se presenta este último como contacto continuo.
- EncounterSearch, CuriousExplorer, Navigation y SpatialWorld: exploración por sectores, mapa parcial, desvíos, aprendizaje de trayectorias, recuperación.
- BattleVision, YoloRuntime, YoloTargetTracker y ActionGate: detección visual, fusión, confirmación de identidad, vetos de ataques.
- TowerTactics/SiegePlanner: asedio con cobertura, retirada ante daño, rutas alternativas.
- CombatTiming, CombatTactics y DyrrothTactics: cadencia, seguimiento de efectos, combos y aprendizaje basado en resultados.

## Verificación

- 35 sondas JVM, incluida ContinuousMotionProbe, ejecutadas localmente con javac 21 en modo source/target 17. Fixtures, no partidas reales.
- CI mantiene compilación Java 17, assembleDebug y lintDebug, y genera AION-debug.apk con SHA-256.
- Panel de percepción: capturas anticipadas consumidas/solicitadas, fallos, estado motor, gesto completado/enviado, avance observado y ausencia de avance.

## Límites y criterios para evaluación en dispositivo

No se declara una locomoción fluida validada en el Samsung Galaxy A21S sin realizar pruebas autorizadas de dispositivo. La frecuencia efectiva de captura/decisión se mide, no se supone 20–30 Hz: la API de captura y el procesamiento limitan su velocidad y la ejecución continúa usando un único propietario de gestos. No se ha trasladado aún todo el procesamiento HUD ni el aprendizaje a trabajadores independientes. El modelo YOLO de juego debe importarse con pesos específicos entrenados y validados; no se incluyen pesos ni métricas inventadas.

Verificar al menos cinco recorridos de 30 s, comparando avance confirmado, cancelaciones, tiempo sin movimiento, antigüedad de captura y cambio de objetivo con la 0.43.8; registrar diez encuentros y cinco aproximaciones a estructuras con cobertura. Reproducir solo en entornos autorizados, sin modificar ni evadir las restricciones del juego. No considerar impacto, eliminación o victoria sin evidencia visual comparable.
