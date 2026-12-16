package com.binitech.pdv.utils;

import java.text.Normalizer;
import java.util.Locale;

public final class Slugs {

  private Slugs() {}

  public static String of(String name) {
    return Normalizer.normalize(name, Normalizer.Form.NFD)
        .replaceAll("\\p{M}", "")
        .toLowerCase(Locale.ROOT)
        .replaceAll("[^a-z0-9]++", "-")
        .replaceAll("(?:^-++)|(?:-++$)", "");
  }
}
