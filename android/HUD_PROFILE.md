# AION — perfil del Galaxy A21s (0.49.4)

## Activar una sesión

1. Abre **Sesión autónoma**, revisa el cliente seleccionado y pulsa **Activar inteligencia artificial**.
2. Si falta el servicio, toca **Abrir accesibilidad** en el aviso. En **Aplicaciones instaladas** o **Servicios instalados**, elige **AION · Control del cliente** y activa el interruptor. Este acceso permite observar la pantalla y enviar gestos.
3. Vuelve a AION. La aplicación espera hasta seis segundos a que Android conecte el servicio. Si el interruptor ya estaba encendido y la conexión no llega, desactívalo y actívalo de nuevo.
4. Cuando aparezca **Confirmar sesión**, revisa el cliente y el modo. Confirma únicamente si tienes autorización. También puedes cancelar y usar **Prueba real de gestos** para comprobar el servicio dentro de AION.

La versión de prueba usa el nombre **AION TEST · Control del cliente** y tiene un interruptor independiente.

## De inicio a partida

La etiqueta de **Detener AION** muestra la fase que reconoce en pantalla.

| Fase | Qué comprueba AION | Qué hace |
|---|---|---|
| INICIO | Barra inferior, icono de Modo, insignia de rango, estrellas y texto del botón dorado | Si coincide con Clasificatoria, pulsa el botón en (1364, 638). Si necesitas otro modo, abre Modo en (1106, 637). Ante una etiqueta desconocida, lee el texto del botón antes de decidir. |
| SALA | Tarjetas de jugadores, modo elegido y botón dorado activo | Confirma en dos capturas y pulsa Comenzar Juego. Si se inició en la sala, lee el título. |
| EN COLA | Botón azul Volver a Sala o contador superior sobre el inicio | Espera sin tocar. Al reaparecer el inicio dorado estable puede volver a intentarlo. |
| ENTRAR | Dos bordes de la V iluminados y botón dorado activo | Pulsa Entrar y espera a los demás cuando el botón se desactiva. |
| DYRROTH | Pestaña Héroes, panel lateral, Fijar gris y retrato disponible | Busca en ambas columnas. Confirma la posición en dos capturas y toca el retrato. |
| VISTA PREVIA | Panel de héroes o habilidades visibles | Busca el aro alrededor del retrato de Dyrroth o lee el nombre en el encabezado. |
| FIJAR | Dyrroth en la vista previa y botón dorado | Mide la posición del botón y pulsa en el centro. |
| VERIFICANDO | Android completó el gesto | Si transcurre un segundo y una captura nueva confirma a Dyrroth y Fijar dorado, vuelve a pulsar en la posición actual. |
| FIJADO | Aparece Desbloquear | Espera la carga sin volver a tocar el botón. El paso a la carga o al combate también detiene los reintentos. |

Cuando la lista cambia de orden, AION busca el retrato por su contraste y color.
Si no lo encuentra, lee los nombres del panel y puede deslizar la lista.
Si el retrato de Dyrroth está atenuado y sin aro durante la elección inicial, muestra **OCUPADO** y espera.

## Controles

Referencia de pantalla horizontal: 1536 × 691. Los puntos son centros de contacto,
con origen en la esquina superior izquierda; se escalan para la resolución de
captura real. Se conservan las coordenadas mientras esté confirmado el HUD.

| Control | X | Y | Función y decisión |
|---|---:|---:|---|
| Cerrar anuncio X | 1299 | 84 | Cerrar inmediatamente cuando coincidan el icono X y el fondo oscurecido; reobservar y volver al flujo de menú. |
| Comenzar Juego | 578 | 575 | Iniciar el modo elegido cuando se confirma el botón de la sala. Entrar tiene su propio control. |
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

## Fijar y salida de base

- La altura de **Fijar** puede cambiar. AION mide las dos franjas doradas a ambos lados del texto para encontrar el centro del botón. Si el panel de héroes es visible, puede hacerlo antes de que aparezcan las habilidades.
- En base segura, el primer gesto utiliza el HUD de 384 px, mapa, vida y corredores, antes de inferencias opcionales. No se amplía la antigüedad máxima de la captura.

## Decisiones de AION 0.49.0

La sala conserva las etiquetas de accesibilidad que acompañan a cada captura.
Si un texto de vinculación de cuenta coincide con el control detectado o con
el centro calibrado de inicio, AION espera otra lectura. Una captura de menú
de más de dos segundos pierde su validez para iniciar o aceptar una partida.
El cierre de avisos conserva su límite de 3,5 segundos.

Cuando sólo se reconoce el HUD de combate, el joystick prueba desvíos a ambos
lados del rumbo inicial y vuelve al rumbo de referencia. Sin evidencia de
avance alterna deslizamiento y arrastre con pausa. Después de un bloqueo o
cancelación necesita tres avances observados para recuperar el gesto continuo.
El contador de avance requiere una medición del minimapa o del terreno.

La retirada tiene prioridad sobre la búsqueda de rivales. Los umbrales de
vida son 22 % en condiciones normales, 30 % bajo presión y 45 % en inferioridad
numérica local. La primera lectura permite apartarse. Dos lecturas confirman
la retirada, que se mantiene hasta llegar al 35 % o al 50 % si persiste la
inferioridad. Una lectura perdida se tolera por un máximo de 1,5 segundos.
Estos valores son criterios de decisión ajustables en CombatTactics.

Para escapar con la segunda habilidad de Dyrroth se exige un rival cercano
confirmado, un corredor despejado, disponibilidad de la habilidad y una dirección
segura ante la torre. Si falta esa evidencia, AION intenta caminar. Cuando no
encuentra salida segura, vuelve a observar. El regreso a base se interrumpe
ante una amenaza nueva.

### Cómo comprobar el cambio

La simulación de Android extrae el método de decisión de AgentService. En el
escenario sin mapa ni terreno, con 15 gestos y 472,5 unidades de recorrido,
la distancia entre inicio y fin pasó de 31,5 a 337,6 unidades simuladas.
El agente recibió cero créditos de aprendizaje por ese recorrido porque
no contó con observaciones para medirlo.

Para comprobar el comportamiento en un entorno de práctica autorizado, observa
primero el inicio de partida y la selección de Dyrroth. Al salir de la base,
compara los gestos completados con los avances observados en el diagnóstico.
Un gesto aceptado por Android puede dejar al personaje quieto. Las pruebas
automáticas no verifican la respuesta física del Galaxy A21s.
