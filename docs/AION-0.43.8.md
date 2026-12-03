# AION 0.43.8 — búsqueda de encuentros

- El contador de búsqueda comienza con un jugador confirmado dentro de la partida. Tras 4 s continuos sin evidencia de un héroe rival, el planificador puede abandonar la ruta rutinaria de asedio o farmeo para realizar reconocimiento.
- Se evalúan sectores del mapa, avance relativo entre bases, oleadas visibles, experiencia persistente de encuentros y visitas recientes; las áreas de torres enemigas se excluyen como destinos de reconocimiento.
- Si no hay avance, el destino se sustituye tras 2,6 s de búsqueda estancada; un objetivo no completado se revisa también tras 6,5 s. Los sectores descartados tienen 12 s de enfriamiento.
- Los contactos visuales, no los iconos aislados del minimapa, refuerzan la memoria de encuentros. Cada sector recibe evidencia negativa débil cuando el desplazamiento real no produce contacto. No se cuenta como derrota, muerte o ausencia comprobada de enemigos.
- La prioridad de un rival reciente del minimapa se mantiene. El seguimiento de mapas no autoriza ataques ciegos. Las restricciones de peligro, retirada, terreno y estructuras siguen vigentes.
- Los indicadores de búsqueda se muestran tanto en el panel de percepción como en el estado de ejecución.

Las pruebas JVM usan secuencias controladas, no partidas reales. Sin pesos YOLO entrenados, el reconocimiento sigue dependiendo de las señales disponibles del HUD. El umbral de 4 s se refiere a decisión de búsqueda, no una promesa de encontrar un rival en 4 s.
