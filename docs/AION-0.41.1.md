# AION 0.41.1 — Expansión de combate
* Predictor ampliado de 24x32x3 (899 pesos) a 40x320x3 (14.083 pesos), 15,67x. Incluye contexto de presión, tendencias de salud, movimiento, torres, oleadas, enemigos del minimapa y habilidades disponibles.
* Conserva inferencia de la red anterior al ampliar sus pesos, y conserva los contadores de aprendizaje. Repetición equilibrada de hasta 160 observaciones reales (32 por acción), guardada con CRC.
* 40 tiempos de anticipación por habilidad direccional, 10 hipótesis de desplazamiento y filtrado geométrico previo a inferencia costosa. Se puntúan solo las mejores cuatro alternativas por habilidad y hasta ocho movimientos. 
* Planificador de cuatro decisiones hipotéticas que estima alcance, daño, salud, ira, presión, reducción de defensa, disponibilidad y oportunidad de retirada. Las decisiones futuras no se ejecutan sin volver a observar y validar; no son datos de entrenamiento.
* Adquisición táctica de enemigos visibles mediante distancia, evidencia de vida, seguridad de torre y continuidad de identidad. Mantiene objetivo durante combos mientras sea observable; nunca convierte ocultaciones en objetivos.
* Evasión: 80 direcciones, 48 intervalos y 3 escenarios por amenaza (14,4x la resolución nominal de 32x25x1, aproximadamente); hasta seis amenazas urgentes, exposición, salida, incertidumbre y latencia. 
* Verifica actualidad de la captura en el momento real del despacho ofensivo. Conserva vetos de seguridad, recarga, segunda fase confirmada, navegación y torre.
* Las pruebas JVM son escenarios controlados, no partidas ni mediciones Android; los pesos adicionales empiezan sin experiencia real. El aumento de capacidad no prueba una ganancia 10x en tasa de victorias.
