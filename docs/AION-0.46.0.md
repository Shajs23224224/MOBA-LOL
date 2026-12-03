# AION 0.46.0 — diagnóstico de entrada Android

Cambios dirigidos al síntoma de inmovilidad (no se añade otro sistema neuronal).

* Inicio mediante un único contacto de 950–1350 ms cuando hay una ruta segura, con desplazamiento rápido del centro del joystick y mantenimiento. No necesita un segundo despacho para que el primer contacto avance.
* Continuación de contacto únicamente al observar avance en el minimapa; tras cancelaciones o dos observaciones estacionarias vuelve a gestos finitos, con offset alternativo. La ausencia de posición verificable no cuenta como prueba de avance.
* Contadores independientes de órdenes, aceptación Android, finalización y avance observado. El HUD muestra el motivo de espera; focos transitorios no provocan el abandono inmediato de sesión.
* Prueba local de entrada real: en la sesión, **PRUEBA REAL DE GESTOS (ANDROID)** mide ACTION_DOWN/MOVE/UP/CANCEL, duración y desplazamiento en la pantalla de AION, tanto con contacto finito como continuado. No ejecuta gestos en otras apps durante la prueba. No es una simulación de combate.
* La prueba de aceptación exige un solo DOWN, un solo UP, movimiento, sin CANCEL y contacto de al menos 850 ms.
* El test JVM verifica la lógica de backend y telemetría, no la capacidad de inyección real del dispositivo. La prueba física y el avance dentro del cliente autorizado deben verificarse en el teléfono.

Para reproducir: activa el servicio AION, realiza ambas pruebas sin tocar la pantalla y comprueba el resultado. Inicia una partida autorizada; si no avanza, conserva la lectura de la banda «Detener AION». Órdenes 0 apunta a bloqueo previo a despacho; Android 0 con órdenes positivas indica rechazo; fin 0 indica ausencia de finalización; avance 0 sin evidencia de posición no implica por sí solo ausencia de contacto.
