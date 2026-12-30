package mx.ataraxia.gato;

/** Los seis estados del gato. x: lugar del cuarto (cuadrícula de 4 px) donde hace su pose. */
enum Estado {
    PIENSA("Pensando", "Claude está trabajando", 0xff8fb8ff, 48, R.drawable.bg_piensa, 0),
    ESCRIBE("Escribiendo", "Editando un archivo", 0xff2fbfae, 132, R.drawable.bg_escribe, R.array.escribe),
    PRUEBA("Probando", "Corriendo pruebas", 0xffbfe6ff, 88, R.drawable.bg_prueba, R.array.prueba),
    PERMISO("¡Te necesito!", "Toca para abrir Claude", 0xffffd21f, 80, R.drawable.bg_permiso, R.array.permiso),
    LISTO("¡Listo!", "Claude terminó", 0xff8fe3b0, 84, R.drawable.bg_listo, R.array.listo),
    DUERME("Dormido", "Sin sesión activa", 0xff4f58ab, 20, R.drawable.bg_duerme, R.array.duerme);

    final String nombre, detalle;
    final int color, x, fondo, pose;

    Estado(String nombre, String detalle, int color, int x, int fondo, int pose) {
        this.nombre = nombre; this.detalle = detalle; this.color = color;
        this.x = x; this.fondo = fondo; this.pose = pose;
    }

    Estado siguiente() { return values()[(ordinal() + 1) % values().length]; }
}
