# AION 0.46.1 — restauración del inicio de partidas

Regresión reportada: la versión 0.46.0 no inicia partidas como la 0.45.0.

- Se restaura la configuración de accesibilidad y el reconocimiento de la ventana activa de 0.45.0, así como el indicador compacto «Detener AION». Los detalles de diagnóstico se conservan en la pantalla de sesión sin cubrir el menú.
- LobbyPolicy, LobbyVision y la secuencia OCR de menú se mantienen intactos. Se conserva la selección de modalidad, entrada a sala, búsqueda, aceptación, selección/confirmación de Dyrroth, espera de carga y repetición según configuración.
- Las pulsaciones del menú tienen su propio watchdog y recuperación; no modifican el backend del joystick ni su contador de fallos. El joystick mantiene las correcciones 0.46.0.
- La comprobación de integración Android protege el indicador compacto y los límites entre menú y motor. Las pruebas JVM verifican la secuencia de pantallas y decisiones; no sustituyen la comprobación en el dispositivo y un cliente autorizado.
