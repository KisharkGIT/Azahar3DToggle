package dev.mmrock9.azahar3dtoggle;
import java.nio.file.*;
public class T { public static void main(String[] a) throws Exception {
  String e = new String(Files.readAllBytes(Paths.get("emuladores.json")), "UTF-8");
  String p1 = IisuSetup.patchEmulators(e, "dev.mmrock9.azahar3dtoggle");
  Files.write(Paths.get("out_emu.json"), p1.getBytes("UTF-8"));
  System.out.println("idempotent=" + IisuSetup.patchEmulators(p1, "dev.mmrock9.azahar3dtoggle").equals(p1));
  String s = new String(Files.readAllBytes(Paths.get("supported_emuladores.json")), "UTF-8");
  String q = IisuSetup.patchSupported(s, "dev.mmrock9.azahar3dtoggle");
  Files.write(Paths.get("out_sup.json"), q.getBytes("UTF-8"));
  System.out.println("sup idempotent=" + IisuSetup.patchSupported(q, "dev.mmrock9.azahar3dtoggle").equals(q));
  // a file whose Azahar entry is minified on one line
  String m = "{\"emulators\":[{\"id\":\"AZAHAR\",\"routeType\":\"uri\",\"commands\":[{\"command\":\"x {y}\"}]}]}";
  Files.write(Paths.get("out_min.json"), IisuSetup.patchEmulators(m, "dev.mmrock9.azahar3dtoggle").getBytes("UTF-8"));
  System.out.println("no azahar -> " + IisuSetup.patchEmulators("{\"a\":1}", "p"));
}}
