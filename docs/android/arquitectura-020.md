# AION 0.20.0 — núcleo adaptativo móvil

## Implementación real
- 869 modelos compactos especializados: 128 expertos tácticos anteriores, 160 roles con 4 redes independientes (política, crítico, dinámica, incertidumbre), 101 autoencoders (codificador y decodificador entrenados conjuntamente). Se suman a las redes auxiliares y a los modelos PPO/SAC/dinámica global; no equivalen a 869 redes densas de 2048 unidades. Los roles se enrutan por familia de acción, distancia y salud. Se consultan solo dos roles por candidato. Sus redes de inferencia usan pesos INT8 recalibrados tras cada actualización FP32.
- PPO discreto con máscara, ratio de probabilidades registrado en el muestreo real, objetivo recortado, crítico y minibatches de 12. Solo experiencias de una acción seleccionada por el actor reciben actualización PPO; las acciones sobrescritas por estrategia o exploración no se atribuyen al actor.
- SAC motor fuera de política, actor gaussiano con tanh, dos críticos independientes, redes objetivo suavizadas, regularización de entropía y repetición. Ajusta una fracción acotada de la duración y dirección propuesta tras 40 actualizaciones, sin eliminar las restricciones de navegación.
- Modelo neuronal de dinámica y recompensa con búsqueda PUCT/MCTS de 32 iteraciones, horizonte 3, activada tras 24 transiciones y 3 observaciones por acción. Es una versión compacta de planificación inspirada en MuZero, no una reproducción completa de MuZero.
- 12 memorias persistentes separadas: observación, episodio, habilidad, terreno, entidad, misión, táctica, economía, amenaza, resultado, error y checkpoint. Repetición de transiciones observadas para dinámica, roles y SAC; PPO no se entrena fuera de política.
- Archivo privado independiente por cliente, CRC32, escritura atómica en hilo de disco. Exportación explícita de hasta 256 experiencias como JSONL para entrenamiento autorizado. No exporta pantallas ni datos de otras aplicaciones.
- El controlador motor 0.19 se conserva. No hay pesos profesionales preentrenados.

## Pruebas
AdaptiveBrainProbe valida por separado el aprendizaje de recompensa y transición, búsqueda PUCT, objetivo PPO, entrenamiento SAC, activación selectiva de roles, restauración de pesos y las 12 memorias, corrupción de checkpoint y conexión al aprendizaje de OnlinePolicy. Son transiciones controladas para test unitario; no representan una prueba de rendimiento en partidas. La prueba física y métricas de captura-a-gesto deben medirse en el dispositivo.

## Restricción física
El diseño denso de 16 capas ocultas de ancho 2048 más 32 capas intermedias por red es un objetivo de infraestructura externa. Solo sus 15 transiciones ocultas requieren al menos 54.672.752.640 pesos (>27 GB INT4) antes de capas intermedias, cabezas, activaciones y optimizador. No es ejecutable como conjunto denso en el A21s. Las redes móviles son compactas y selectivas. La tasa de captura del servicio de accesibilidad no es 60 FPS ni se ha medido latencia real 10-50 ms en el teléfono.
