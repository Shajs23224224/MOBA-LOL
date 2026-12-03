# AION 0.43.7 — continuidad y percepción

Sobre la rama 0.43.6, sin sustituir los modelos ni sus archivos de aprendizaje.

- El centro confirmado del joystick se conserva durante una continuación física aunque la visión detecte la perilla desplazada. La corrección exige evidencia de partida actual e independiente y no se aplica en menús.
- Las decisiones de marcha larga se reevalúan como máximo cada 620 ms de gesto (850 ms en modo compatible, donde no hay continuidad física). El límite no implica levantar el dedo en modo de continuación.
- Las capturas realmente antiguas nunca vuelven a considerarse recientes. Si Android falla al copiar una imagen o procesar el HUD, se libera el gesto y se reintenta.
- Se reduce la frecuencia del detector genérico de objetos, que aporta contexto de memoria pero no confirmación de enemigos. YOLO y HUD mantienen sus vías existentes.
- El panel de percepción muestra tiempos de captura, HUD y decisión/aprendizaje, además de reintentos. No representan FPS medidos.
- Se añaden regresiones JVM para centro de joystick, límites de reevaluación, antigüedad de capturas y plazo de renovación.

La compilación Android y las pruebas JVM se ejecutan mediante el workflow Android. El reconocimiento visual y la continuidad física aún requieren prueba en el dispositivo real; esta versión no incorpora nuevos pesos YOLO ni modifica la configuración aprendida.
