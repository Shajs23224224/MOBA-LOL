# AION 0.19.0 — movimiento sostenido y aprendizaje táctico

## Cambios implementados
- El gesto del joystick usa la duración solicitada (320–620 ms), desliza durante 85 ms y conserva el mismo contacto desplazado durante el resto del intervalo. Cada nuevo comando continúa el contacto; se libera al detener, perder el foco, cambiar a un botón o fallar una captura.
- La navegación favorece la estabilidad angular, con corrección explícita ante atasco. Ya no reemplaza automáticamente toda aproximación cercana por un ataque básico.
- El selector microtáctico evita elegir ataque o habilidad a distancia excesiva cuando hay movimiento disponible; conserva estimaciones de recompensa y restringe la exploración a acciones observables. La estrategia detecta vida crítica relativa al máximo observado y favorece la retirada.
- 128 expertos neuronales compactos independientes, cada uno con 12 entradas, 8 unidades ocultas y 1 salida de recompensa. Enrutamiento determinista por familia de acción, distancia y presión; se consultan dos expertos por candidato, se entrenan con retropropagación al recibir una recompensa medible y se serializan los pesos y contadores por cliente. No constituyen 128 expertos densos de 2048 neuronas. No se afirma haber entrenado los 128.
- Se mantienen CombatNetwork y Policy. El conjunto móvil tiene 49.669 parámetros, sin contar la infraestructura de diagnóstico que no participa en la sesión. No se afirma que incluya todas las redes ni algoritmos de la arquitectura de investigación.
- La sesión exige confirmación explícita de uso en clientes propios o entornos autorizados.

## Verificación
Los cinco programas JVM MatchPolicyProbe, OnlinePolicyProbe, StrategyProbe, CombatProbe y MotorExpertsProbe verifican decisiones, aprendizaje ante observaciones comparables, estrategia, restauración de pesos, duración y estabilidad de dirección. Son pruebas controladas del código, no partidas reales. La prueba de expertos observa una recompensa de 0,8 repetida y exige mejora de predicción y equivalencia tras restaurar los pesos.

## Límites
La interfaz de capturas y gestos de Android no demuestra 60 FPS ni 100 decisiones físicas/s. El joystick debe comprobarse en un dispositivo real, incluida la continuidad del contacto y la respuesta al perder foco. El reconocimiento de entidades, alcance, vida, terreno y habilidades es aproximado y requiere datos etiquetados y evaluación real, con permiso expreso. No se implementaron todavía PPO, SAC, MuZero/MCTS ni 869 redes densas; véase arquitectura-018.md para el presupuesto mínimo y protocolo de evaluación.
