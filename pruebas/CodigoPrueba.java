package mx.ataraxia.gato;

/** Revisa que el teléfono y la PC entiendan el mismo código. Argumento opcional: un mensaje cifrado por la PC. */
public class CodigoPrueba {
    private static void igual(Object a, Object b) { if (!String.valueOf(a).equals(String.valueOf(b))) throw new AssertionError(a + " != " + b); }

    public static void main(String[] a) throws Exception {
        String c = "ABCD2345WXYZ";
        igual(Codigo.limpia("abcd-2345-wxyz"), c);
        igual(Codigo.limpia("oil0-1234-5678"), "011012345678");
        igual(Codigo.limpia("ABCD-2345-WXY!"), null);
        igual(Codigo.limpia("ABCD"), null);
        igual(Codigo.tema(c), "gato03752e51877b10e509f6e4f8");
        igual(Codigo.descifra(c, Codigo.cifra(c, "¡Terminó!")), "¡Terminó!");
        try { Codigo.descifra("000000000000", Codigo.cifra(c, "x")); throw new IllegalStateException(); }
        catch (java.security.GeneralSecurityException bien) { }
        if (a.length > 0) System.out.println("de la PC: " + Codigo.descifra(c, a[0]));
        System.out.println(Codigo.cifra(c, "{\"v\":1,\"h\":1,\"t\":1}"));
    }
}
