package com.antsapps.triples.backend;

import com.google.common.collect.Lists;
import com.google.common.collect.Sets;
import java.io.ByteArrayOutputStream;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Random;
import java.util.Set;

/**
 * Compact binary codec for completed game replay data used in cloud saves.
 *
 * <p>Format header byte:
 *
 * <ul>
 *   <li>{@code 0x01} ({@link #VERSION_BITPACKED_DECI}): Bit-packed canonical valid-triple choice
 *       indices (LSB-first, zero-padded to byte boundary) followed by unsigned LEB128 varint delta
 *       timestamps quantized to tenths of a second (100 ms). The final timestamp delta is omitted
 *       for Classic and Daily games because it is stored in {@code time_elapsed_millis}.
 *   <li>{@code 0x02} ({@link #VERSION_RAW_TRIPLES_DECI}): Fallback storing exact 3-card order per
 *       step (3 bytes/triple) plus 100 ms delta varints. Used when canonical replay cannot
 *       reproduce a game (for example, legacy/synthetic games or rare Arcade games with &gt;23
 *       triples where recycled-card {@code HashSet} bucket order diverged).
 * </ul>
 */
public final class CompactReplayCodec {
  static final byte VERSION_BITPACKED_DECI = 0x01;
  static final byte VERSION_RAW_TRIPLES_DECI = 0x02;
  static final long QUANTIZATION_UNIT_MS = 100L;

  public static final class DecodedReplay {
    public final List<Card> cardsInPlay;
    public final Deck deck;
    public final List<Set<Card>> foundTriples;
    public final List<Long> tripleFindTimes;

    public DecodedReplay(
        List<Card> cardsInPlay,
        Deck deck,
        List<Set<Card>> foundTriples,
        List<Long> tripleFindTimes) {
      this.cardsInPlay = cardsInPlay;
      this.deck = deck;
      this.foundTriples = foundTriples;
      this.tripleFindTimes = tripleFindTimes;
    }
  }

  private enum Mode {
    CLASSIC,
    ARCADE,
    DAILY
  }

  private CompactReplayCodec() {}

  // ==================== Classic ====================

  public static byte[] encodeClassic(ClassicGame game) {
    List<Set<Card>> foundTriples = game.getFoundTriples();
    List<Long> times = game.getTripleFindTimes();
    if (foundTriples.isEmpty() || times.size() < foundTriples.size()) {
      return new byte[0];
    }

    Deck deck = new Deck(new Random(game.getRandomSeed()));
    List<Card> board = Lists.newArrayList();
    Game.initCardsInPlayStatic(board, deck);

    BitWriter choices = new BitWriter();
    for (int i = 0; i < foundTriples.size(); i++) {
      List<List<Card>> sortedTriples = getSortedValidTriples(board);
      int idx = indexOfTriple(sortedTriples, foundTriples.get(i));
      if (idx < 0) {
        return encodeRawFallback(foundTriples, times, true);
      }
      choices.writeBits(idx, bitWidth(sortedTriples.size()));
      Set<Card> chosen = Sets.newHashSet(sortedTriples.get(idx));
      Game.updateBoardStatic(board, deck, chosen);
    }

    // Verify canonical replay reaches the end of the game (no remaining valid triples).
    if (!getSortedValidTriples(board).isEmpty()) {
      return encodeRawFallback(foundTriples, times, true);
    }

    ByteArrayOutputStream out = new ByteArrayOutputStream();
    out.write(VERSION_BITPACKED_DECI);
    choices.flushTo(out);
    writeQuantizedDeltas(out, times, foundTriples.size() - 1);
    return out.toByteArray();
  }

  public static DecodedReplay decodeClassic(long seed, long timeElapsedMillis, byte[] data) {
    if (data == null || data.length == 0) {
      return emptyClassicOrArcadeReplay();
    }
    byte version = data[0];
    if (version == VERSION_BITPACKED_DECI) {
      return decodeClassicBitpacked(seed, timeElapsedMillis, data);
    } else if (version == VERSION_RAW_TRIPLES_DECI) {
      return decodeRawFallback(Mode.CLASSIC, seed, timeElapsedMillis, 0, data);
    }
    return emptyClassicOrArcadeReplay();
  }

  private static DecodedReplay decodeClassicBitpacked(
      long seed, long timeElapsedMillis, byte[] data) {
    Deck deck = new Deck(new Random(seed));
    List<Card> board = Lists.newArrayList();
    Game.initCardsInPlayStatic(board, deck);

    BitReader reader = new BitReader(data, 1);
    List<Set<Card>> foundTriples = Lists.newArrayList();

    while (true) {
      List<List<Card>> sortedTriples = getSortedValidTriples(board);
      if (sortedTriples.isEmpty()) {
        break;
      }
      int idx = reader.readBits(bitWidth(sortedTriples.size()));
      if (idx < 0 || idx >= sortedTriples.size()) {
        return emptyClassicOrArcadeReplay();
      }
      Set<Card> chosen = Sets.newHashSet(sortedTriples.get(idx));
      foundTriples.add(chosen);
      Game.updateBoardStatic(board, deck, chosen);
    }

    if (foundTriples.isEmpty()) {
      return new DecodedReplay(board, deck, foundTriples, Collections.<Long>emptyList());
    }

    List<Long> times =
        readQuantizedDeltas(
            data, reader.getNextByteOffset(), foundTriples.size() - 1, true, timeElapsedMillis);
    if (times == null) {
      return emptyClassicOrArcadeReplay();
    }
    return new DecodedReplay(board, deck, foundTriples, times);
  }

  // ==================== Arcade ====================

  public static byte[] encodeArcade(ArcadeGame game) {
    List<Set<Card>> foundTriples = game.getFoundTriples();
    List<Long> times = game.getTripleFindTimes();
    if (foundTriples.isEmpty() || times.size() < foundTriples.size()) {
      return new byte[0];
    }

    Deck deck = new Deck(new Random(game.getRandomSeed()));
    List<Card> board = Lists.newArrayList();
    Game.initCardsInPlayStatic(board, deck);

    BitWriter choices = new BitWriter();
    for (int i = 0; i < foundTriples.size(); i++) {
      List<List<Card>> sortedTriples = getSortedValidTriples(board);
      int idx = indexOfTriple(sortedTriples, foundTriples.get(i));
      if (idx < 0) {
        return encodeRawFallback(foundTriples, times, false);
      }
      choices.writeBits(idx, bitWidth(sortedTriples.size()));
      Set<Card> chosen = Sets.newHashSet(sortedTriples.get(idx));
      Game.updateBoardStatic(board, deck, chosen);
      deck.readdCards(chosen.toArray(new Card[0]));
    }

    // Verify recycled-card HashSet bucket order did not cause board divergence (>23 triples).
    if (!game.getCardsInPlay().isEmpty() && !board.equals(game.getCardsInPlay())) {
      return encodeRawFallback(foundTriples, times, false);
    }

    ByteArrayOutputStream out = new ByteArrayOutputStream();
    out.write(VERSION_BITPACKED_DECI);
    choices.flushTo(out);
    writeQuantizedDeltas(out, times, foundTriples.size());
    return out.toByteArray();
  }

  public static DecodedReplay decodeArcade(long seed, int numTriplesFound, byte[] data) {
    if (data == null || data.length == 0) {
      return emptyClassicOrArcadeReplay();
    }
    byte version = data[0];
    if (version == VERSION_BITPACKED_DECI) {
      return decodeArcadeBitpacked(seed, numTriplesFound, data);
    } else if (version == VERSION_RAW_TRIPLES_DECI) {
      return decodeRawFallback(Mode.ARCADE, seed, 0L, numTriplesFound, data);
    }
    return emptyClassicOrArcadeReplay();
  }

  private static DecodedReplay decodeArcadeBitpacked(long seed, int numTriplesFound, byte[] data) {
    if (numTriplesFound < 0) {
      return emptyClassicOrArcadeReplay();
    }
    Deck deck = new Deck(new Random(seed));
    List<Card> board = Lists.newArrayList();
    Game.initCardsInPlayStatic(board, deck);

    BitReader reader = new BitReader(data, 1);
    List<Set<Card>> foundTriples = Lists.newArrayListWithCapacity(numTriplesFound);

    for (int i = 0; i < numTriplesFound; i++) {
      List<List<Card>> sortedTriples = getSortedValidTriples(board);
      if (sortedTriples.isEmpty()) {
        return emptyClassicOrArcadeReplay();
      }
      int idx = reader.readBits(bitWidth(sortedTriples.size()));
      if (idx < 0 || idx >= sortedTriples.size()) {
        return emptyClassicOrArcadeReplay();
      }
      Set<Card> chosen = Sets.newHashSet(sortedTriples.get(idx));
      foundTriples.add(chosen);
      Game.updateBoardStatic(board, deck, chosen);
      deck.readdCards(chosen.toArray(new Card[0]));
    }

    List<Long> times =
        readQuantizedDeltas(data, reader.getNextByteOffset(), foundTriples.size(), false, 0L);
    if (times == null) {
      return emptyClassicOrArcadeReplay();
    }
    return new DecodedReplay(board, deck, foundTriples, times);
  }

  // ==================== Daily ====================

  public static byte[] encodeDaily(DailyGame game) {
    List<Set<Card>> foundTriples = game.getFoundTriples();
    List<Long> times = game.getTripleFindTimes();
    if (foundTriples.isEmpty() || times.size() < foundTriples.size()) {
      return new byte[0];
    }

    List<Card> board = DailyGame.generateCardsForDay(game.getGameDay());
    List<List<Card>> remaining = getSortedValidTriples(board);
    if (foundTriples.size() != remaining.size()) {
      return encodeRawFallback(foundTriples, times, true);
    }

    BitWriter choices = new BitWriter();
    for (int i = 0; i < foundTriples.size(); i++) {
      int idx = indexOfTriple(remaining, foundTriples.get(i));
      if (idx < 0) {
        return encodeRawFallback(foundTriples, times, true);
      }
      // Shrinking list of unfound triples: the final triple requires 0 bits.
      choices.writeBits(idx, bitWidth(remaining.size()));
      remaining.remove(idx);
    }

    ByteArrayOutputStream out = new ByteArrayOutputStream();
    out.write(VERSION_BITPACKED_DECI);
    choices.flushTo(out);
    writeQuantizedDeltas(out, times, foundTriples.size() - 1);
    return out.toByteArray();
  }

  public static DecodedReplay decodeDaily(DailyGame.Day day, long timeElapsedMillis, byte[] data) {
    List<Card> board = DailyGame.generateCardsForDay(day);
    Deck emptyDeck = new Deck(Collections.<Card>emptyList());
    if (data == null || data.length == 0) {
      return new DecodedReplay(
          board, emptyDeck, Collections.<Set<Card>>emptyList(), Collections.<Long>emptyList());
    }
    byte version = data[0];
    if (version == VERSION_BITPACKED_DECI) {
      return decodeDailyBitpacked(board, emptyDeck, timeElapsedMillis, data);
    } else if (version == VERSION_RAW_TRIPLES_DECI) {
      return decodeRawFallback(Mode.DAILY, day.getSeed(), timeElapsedMillis, 0, data, board);
    }
    return new DecodedReplay(
        board, emptyDeck, Collections.<Set<Card>>emptyList(), Collections.<Long>emptyList());
  }

  private static DecodedReplay decodeDailyBitpacked(
      List<Card> board, Deck emptyDeck, long timeElapsedMillis, byte[] data) {
    List<List<Card>> remaining = getSortedValidTriples(board);
    int total = remaining.size();
    BitReader reader = new BitReader(data, 1);
    List<Set<Card>> foundTriples = Lists.newArrayListWithCapacity(total);

    for (int i = 0; i < total; i++) {
      int idx = reader.readBits(bitWidth(remaining.size()));
      if (idx < 0 || idx >= remaining.size()) {
        return new DecodedReplay(
            board, emptyDeck, Collections.<Set<Card>>emptyList(), Collections.<Long>emptyList());
      }
      List<Card> chosen = remaining.remove(idx);
      foundTriples.add(Sets.newHashSet(chosen));
    }

    if (foundTriples.isEmpty()) {
      return new DecodedReplay(board, emptyDeck, foundTriples, Collections.<Long>emptyList());
    }

    List<Long> times =
        readQuantizedDeltas(
            data, reader.getNextByteOffset(), foundTriples.size() - 1, true, timeElapsedMillis);
    if (times == null) {
      return new DecodedReplay(
          board, emptyDeck, Collections.<Set<Card>>emptyList(), Collections.<Long>emptyList());
    }
    return new DecodedReplay(board, emptyDeck, foundTriples, times);
  }

  // ==================== Raw Fallback (0x02) ====================

  private static byte[] encodeRawFallback(
      List<Set<Card>> foundTriples, List<Long> times, boolean omitLastDelta) {
    ByteArrayOutputStream out = new ByteArrayOutputStream();
    out.write(VERSION_RAW_TRIPLES_DECI);
    writeVarint(out, foundTriples.size());
    for (Set<Card> triple : foundTriples) {
      for (Card c : triple) {
        out.write(Utils.cardToByte(c) & 0xFF);
      }
    }
    int deltaCount = omitLastDelta ? foundTriples.size() - 1 : foundTriples.size();
    writeQuantizedDeltas(out, times, deltaCount);
    return out.toByteArray();
  }

  private static DecodedReplay decodeRawFallback(
      Mode mode, long seed, long timeElapsedMillis, int expectedCount, byte[] data) {
    return decodeRawFallback(mode, seed, timeElapsedMillis, expectedCount, data, null);
  }

  private static DecodedReplay decodeRawFallback(
      Mode mode,
      long seed,
      long timeElapsedMillis,
      int expectedCount,
      byte[] data,
      List<Card> prebuiltDailyBoard) {
    VarintResult countRes = readVarint(data, 1);
    if (countRes == null || countRes.value < 0 || countRes.value > 10000) {
      return mode == Mode.DAILY
          ? new DecodedReplay(
              prebuiltDailyBoard,
              new Deck(Collections.<Card>emptyList()),
              Collections.<Set<Card>>emptyList(),
              Collections.<Long>emptyList())
          : emptyClassicOrArcadeReplay();
    }
    int count = (int) countRes.value;
    int pos = countRes.nextOffset;
    if (pos + count * 3 > data.length) {
      return mode == Mode.DAILY
          ? new DecodedReplay(
              prebuiltDailyBoard,
              new Deck(Collections.<Card>emptyList()),
              Collections.<Set<Card>>emptyList(),
              Collections.<Long>emptyList())
          : emptyClassicOrArcadeReplay();
    }

    List<Set<Card>> foundTriples = Lists.newArrayListWithCapacity(count);
    for (int i = 0; i < count; i++) {
      Set<Card> triple = Sets.newHashSet();
      triple.add(Utils.cardFromByte(data[pos++]));
      triple.add(Utils.cardFromByte(data[pos++]));
      triple.add(Utils.cardFromByte(data[pos++]));
      foundTriples.add(triple);
    }

    boolean omitLast = (mode == Mode.CLASSIC || mode == Mode.DAILY) && count > 0;
    List<Long> times =
        readQuantizedDeltas(data, pos, omitLast ? count - 1 : count, omitLast, timeElapsedMillis);
    if (times == null) {
      return mode == Mode.DAILY
          ? new DecodedReplay(
              prebuiltDailyBoard,
              new Deck(Collections.<Card>emptyList()),
              Collections.<Set<Card>>emptyList(),
              Collections.<Long>emptyList())
          : emptyClassicOrArcadeReplay();
    }

    if (mode == Mode.DAILY) {
      return new DecodedReplay(
          prebuiltDailyBoard, new Deck(Collections.<Card>emptyList()), foundTriples, times);
    }

    Deck deck = new Deck(new Random(seed));
    List<Card> board = Lists.newArrayList();
    Game.initCardsInPlayStatic(board, deck);
    for (Set<Card> triple : foundTriples) {
      Game.updateBoardStatic(board, deck, triple);
      if (mode == Mode.ARCADE) {
        deck.readdCards(triple.toArray(new Card[0]));
      }
    }
    return new DecodedReplay(board, deck, foundTriples, times);
  }

  // ==================== Helpers ====================

  private static DecodedReplay emptyClassicOrArcadeReplay() {
    return new DecodedReplay(
        Collections.<Card>emptyList(),
        new Deck(Collections.<Card>emptyList()),
        Collections.<Set<Card>>emptyList(),
        Collections.<Long>emptyList());
  }

  static List<List<Card>> getSortedValidTriples(List<Card> board) {
    List<Set<Card>> valid = Game.getAllValidTriples(board);
    List<List<Card>> canonical = new ArrayList<>(valid.size());
    for (Set<Card> triple : valid) {
      canonical.add(canonicalizeTriple(triple));
    }
    Collections.sort(canonical, CompactReplayCodec::compareCanonicalTriples);
    return canonical;
  }

  private static List<Card> canonicalizeTriple(Set<Card> triple) {
    List<Card> cards = new ArrayList<>(triple);
    Collections.sort(cards);
    return cards;
  }

  private static int compareCanonicalTriples(List<Card> a, List<Card> b) {
    for (int i = 0; i < 3; i++) {
      int cmp = a.get(i).compareTo(b.get(i));
      if (cmp != 0) {
        return cmp;
      }
    }
    return 0;
  }

  private static int indexOfTriple(List<List<Card>> sortedTriples, Set<Card> target) {
    if (target.size() != 3) {
      return -1;
    }
    List<Card> canon = canonicalizeTriple(target);
    return Collections.binarySearch(
        sortedTriples, canon, CompactReplayCodec::compareCanonicalTriples);
  }

  static int bitWidth(int count) {
    if (count <= 1) {
      return 0;
    }
    return 32 - Integer.numberOfLeadingZeros(count - 1);
  }

  private static void writeQuantizedDeltas(
      ByteArrayOutputStream out, List<Long> times, int countToWrite) {
    long prevQ = 0L;
    for (int i = 0; i < countToWrite; i++) {
      long q = Math.round(times.get(i) / (double) QUANTIZATION_UNIT_MS);
      long delta = Math.max(0L, q - prevQ);
      writeVarint(out, delta);
      prevQ = Math.max(prevQ, q);
    }
  }

  private static List<Long> readQuantizedDeltas(
      byte[] data,
      int startOffset,
      int countToRead,
      boolean appendFinalTime,
      long finalTimeMillis) {
    List<Long> times = Lists.newArrayListWithCapacity(countToRead + (appendFinalTime ? 1 : 0));
    int pos = startOffset;
    long prevQ = 0L;
    for (int i = 0; i < countToRead; i++) {
      VarintResult res = readVarint(data, pos);
      if (res == null) {
        return null;
      }
      prevQ += res.value;
      times.add(prevQ * QUANTIZATION_UNIT_MS);
      pos = res.nextOffset;
    }
    if (appendFinalTime) {
      times.add(Math.max(prevQ * QUANTIZATION_UNIT_MS, finalTimeMillis));
    }
    return times;
  }

  private static void writeVarint(ByteArrayOutputStream out, long value) {
    long v = value;
    while ((v & ~0x7FL) != 0) {
      out.write((int) ((v & 0x7FL) | 0x80L));
      v >>>= 7;
    }
    out.write((int) v);
  }

  private static final class VarintResult {
    final long value;
    final int nextOffset;

    VarintResult(long value, int nextOffset) {
      this.value = value;
      this.nextOffset = nextOffset;
    }
  }

  private static VarintResult readVarint(byte[] data, int offset) {
    long result = 0L;
    int shift = 0;
    int pos = offset;
    while (pos < data.length && shift < 64) {
      byte b = data[pos++];
      result |= (long) (b & 0x7F) << shift;
      if ((b & 0x80) == 0) {
        return new VarintResult(result, pos);
      }
      shift += 7;
    }
    return null;
  }

  private static final class BitWriter {
    private final ByteArrayOutputStream out = new ByteArrayOutputStream();
    private int acc = 0;
    private int bitCount = 0;

    void writeBits(int value, int width) {
      if (width <= 0) {
        return;
      }
      acc |= (value & ((1 << width) - 1)) << bitCount;
      bitCount += width;
      while (bitCount >= 8) {
        out.write(acc & 0xFF);
        acc >>>= 8;
        bitCount -= 8;
      }
    }

    void flushTo(ByteArrayOutputStream target) {
      if (bitCount > 0) {
        out.write(acc & 0xFF);
        acc = 0;
        bitCount = 0;
      }
      byte[] bytes = out.toByteArray();
      target.write(bytes, 0, bytes.length);
    }
  }

  private static final class BitReader {
    private final byte[] data;
    private int bytePos;
    private int acc = 0;
    private int bitCount = 0;

    BitReader(byte[] data, int startOffset) {
      this.data = data;
      this.bytePos = startOffset;
    }

    int readBits(int width) {
      if (width <= 0) {
        return 0;
      }
      while (bitCount < width) {
        if (bytePos >= data.length) {
          return -1;
        }
        acc |= (data[bytePos++] & 0xFF) << bitCount;
        bitCount += 8;
      }
      int mask = (1 << width) - 1;
      int value = acc & mask;
      acc >>>= width;
      bitCount -= width;
      return value;
    }

    int getNextByteOffset() {
      return bytePos;
    }
  }
}
