# AION: diseño de entrenamiento y ejecución

## Implementación móvil 0.18

La sesión ejecuta visión del HUD, OCR, navegación local, estrategia por opciones, memoria de preferencias y dos redes que puntúan acciones factibles. Policy tiene 34.628 parámetros FP32. Su codificador inicial se mantiene fijo; se actualizan sus salidas de acción, valor y predicción del siguiente vector observado. CombatNetwork tiene 577 parámetros y retropropaga la recompensa a sus dos capas. Las redes empiezan sin experiencia de partidas y guardan pesos por cliente. La predicción auxiliar no constituye una implementación de MuZero. El control mantiene el mismo contacto del joystick entre decisiones de movimiento y lo termina al cambiar de acción.

## Arquitectura de investigación propuesta

Separar el profesor distribuido del alumno móvil. La especificación de 869 redes independientes, 16 capas de ancho 2048, requiere 54.672.752.640 pesos solo para las quince transiciones ocultas por red. En INT4 son 27,34 GB decimales antes de escalas, activaciones, entradas, salidas, optimizador, 32 capas intermedias y memorias. La activación selectiva reduce el cómputo por paso; la residencia de los pesos necesita presupuesto propio. La arquitectura completa requiere infraestructura y experiencias autorizadas para entrenar y evaluar.

| Componente propuesto | Entrada, salida y función |
|---|---|
| Percepción | CNN para capturas y minimapa, codificador de audio para eventos del cliente con marcas de tiempo, OCR para objetivos. Una GNN representa entidades visibles y relaciones espaciales. Registrar incertidumbre y ausencia por modalidad. |
| Fusión | Tokens por entidad en un espacio de 4096 dimensiones. Router con 32 mecanismos de atención y selección top-k sobre 128 expertos MoE; medir el uso de expertos antes de ampliar capacidad. |
| 869 redes y 160 agentes | Distribución propuesta de redes: 128 expertos del router, 160 políticas de rol, 160 críticos por rol, 160 predictores de transición, 160 estimadores de incertidumbre y 101 codificadores auxiliares. Los agentes comparten un árbitro de acción y se especializan con pérdidas y datos por función. |
| Diseño por red | 16 capas ocultas de 2048 y 32 transformaciones intermedias residuales. Las 16 cabezas cubren acción discreta, dirección, distancia, duración, objetivo, habilidad, compra, retirada, misión, fase, recompensa, valor, peligro, transición, confianza y terminación. Enmascarar cabezas sin etiqueta aplicable. |
| Entrenamiento | PPO para opciones discretas. SAC para dirección y duración continuas. Entrenar dinámica y recompensa sobre transiciones reales; habilitar planificación tipo MuZero con MCTS únicamente cuando supere la política sin búsqueda en evaluación retenida. Interrumpir la búsqueda al vencer el presupuesto temporal. |
| Memoria | Persistir por versión: observaciones, episodios, habilidades, terreno, entidades, misiones, tácticas, economía, amenazas, resultados, errores y checkpoints. Repetición estratificada, mezcla de experiencias antiguas y recuperación de un checkpoint si empeoran las partidas retenidas. |
| Adaptación | Metaentrenar por héroe y mapa con partición independiente por partida. Comparar decisiones y consecuencias en situaciones equivalentes; registrar asociaciones como hipótesis hasta contar con repetición suficiente. |
| Despliegue | Destilar distribuciones de acciones y valores del profesor en el alumno. Calibrar INT8 o INT4 sobre escenas reales. Paralelizar lectura de misión y percepción y descartar observaciones caducadas. Seleccionar modelo según memoria, temperatura y latencia p95. |

## Criterios de validación

Medir por separado FPS del juego, frecuencia de capturas nuevas, decisiones internas y gestos aceptados. Medir captura-a-gesto p50 y p95 en el A21s, tiempo de recuperación tras un atasco, uso máximo de RAM y temperatura tras 30 minutos. A 100 decisiones/s el presupuesto medio es de 10 ms y, a 60 FPS, dos decisiones sucesivas pueden compartir imagen. El bucle actual programa capturas en torno a 520 ms y no cumple esa frecuencia visual.

Comparar reglas, política tabular y política con redes en series de partidas autorizadas con héroe, mapa y rivales comparables. Reportar número de partidas, victorias, objetivos, muertes evitables e intervalos de confianza. Evaluar mapas y rivales retenidos, desactivar cada modalidad por separado y repetir antes y después del aprendizaje continuo. El nivel profesional requiere una evaluación independiente contra jugadores de ese nivel. La prueba de JVM con recompensa controlada solo demuestra actualización y recuperación de pesos, y mide inferencia de una acción en el host.
