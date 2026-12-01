package com.cinematch.service;

import java.util.List;

/** One horizontal row on the home page, e.g. "Because you liked Inception". */
public record MovieRow(String title, String subtitle, List<MovieCard> cards) {
}
