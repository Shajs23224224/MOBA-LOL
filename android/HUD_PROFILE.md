# AION — perfil fijo del Galaxy A21s (0.48.0)

Referencia de pantalla horizontal: 1536 × 691. Los puntos son centros de contacto,
con origen en la esquina superior izquierda; se escalan para la resolución de
captura real. Se conservan las coordenadas mientras esté confirmado el HUD.

| Control | X | Y | Función y decisión |
|---|---:|---:|---|
| Cerrar anuncio X | 1299 | 84 | Cerrar inmediatamente cuando coincidan el icono X y el fondo oscurecido; reobservar y volver al flujo de menú. |
| Comenzar Juego | 578 | 569 | Botón amarillo real de sala; iniciar el modo elegido. Nunca sustituir Entrar. |
| Joystick | 303 | 541 | Mantener contacto y arrastrar; arriba es -Y, abajo +Y, derecha +X, izquierda -X. Combinar ambos ejes para diagonales. |
| Ataque básico | 1285 | 592 | Atacar enemigo, súbdito o estructura confirmado y dentro del alcance; respetar cadencia. |
| Habilidad 1 (AOE) | 1095 | 605 | Área de efecto cercana; apuntar hacia el objetivo, cuando esté disponible. |
| Habilidad 2 (Parpadeo) | 1164 | 478 | Desplazamiento y seguimiento; validar segunda fase, alcance, esquiva y efecto. |
| Habilidad 3 (Daño explosivo) | 1290 | 405 | Definitiva; anticipar objetivo, utilizar si disponible y con posibilidad de impacto. |
| Regresar | 780 | 618 | Retorno a base cuando la vida es baja y la zona es segura. |
| Regen. | 878 | 617 | Recuperación de salud; evitar desperdicio a vida completa. |
| Revitalizar | 974 | 616 | Hechizo de recuperación defensiva; utilizar si hace falta y está disponible. |
| Ampliar minimapa | 315 | 204 | Consultar mapa sólo en zona segura y si existe una forma confirmada de cerrarlo. |

El perfil no sustituye la visión de enemigos, terreno, torres, disponibilidad
de habilidades ni salud. No intenta gestos con el HUD ausente o durante carga.
El modelo aprende de desplazamiento, daño, efecto, vida y otros resultados
observados en el juego, no sólo de los callbacks de Android.

## Selector de modos (0.47.7)

- Clasificatoria: (1018, 461). Clásica: (990, 652).
- Reconocer primero Coliseo azul, tarjeta dorada central, Clásica azul inferior y la barra lateral oscura. Seleccionar únicamente el modo configurado tras dos observaciones.
- Conservar prioridad del cierre de anuncios. Si la sala aparece, pulsar Comenzar Juego; no repetir la selección fuera del selector.

## Confirmación de partida (0.47.8)

- Entrar: (768, 604), centro inferior. La pantalla se valida mediante los dos bordes diagonales de la V central y su contexto azul; sólo pulsar si el botón dorado está activo.
- Acción inmediata sin OCR ni segunda espera; reobservar, reintentar sólo si aún está activo, y esperar a los jugadores si desapareció. Mantener prioridad del cierre de avisos y no tocar en modo manual.

## Sala de partida (0.47.9)

- Comenzar Juego: (578, 575), centro fijo del botón dorado. Se valida la sala mediante tarjetas de invitación y fondo azul, el modo solicitado y el botón activo.
- Ignorar botones sociales, Facebook y texto OCR fuera del botón. Si desaparece, esperar al emparejamiento. Conservar la detección prioritaria de Entrar.

## Fijar y salida de base (0.48.0)

- Fijar: (1340, 656), sólo si la vista previa identifica Dyrroth y se confirma el botón dorado. OCR localizado en el nombre, antes de OCR general.
- En base segura, el primer gesto utiliza el HUD de 384 px, mapa, vida y corredores, antes de inferencias opcionales. No se amplía la antigüedad máxima de la captura.
