package com.aroharetreat.app;

enum Accent {
  Plum(0xff73203f, 0xfff5e4e8, 0xffffb6ca, 0xff512638, 0xff571a34),
  Grove(0xff185944, 0xffdff1e8, 0xff91e1bd, 0xff173e34, 0xff123e30),
  Lagoon(0xff08606b, 0xffdcf2f4, 0xff87dce6, 0xff123e46, 0xff0b4047),
  Indigo(0xff354c97, 0xffe6eaff, 0xffb7c6ff, 0xff2a345f, 0xff242f67),
  Orchid(0xff703d90, 0xfff2e5fa, 0xffe0b6ff, 0xff462857, 0xff49225e),
  Clay(0xff944124, 0xfffbe8dd, 0xffffbc98, 0xff5b3024, 0xff6c2f19);
  final int main, soft, light, deep, shade;

  Accent(int main, int soft, int light, int deep, int shade) {
    this.main = main;
    this.soft = soft;
    this.light = light;
    this.deep = deep;
    this.shade = shade;
  }

  static Accent read(String name) {
    for (Accent c : values()) if (c.name().equals(name)) return c;
    return Plum;
  }
}
