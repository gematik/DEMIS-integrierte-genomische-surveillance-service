package de.gematik.demis.igs.service.service.validation;

/*-
 * #%L
 * Integrierte-Genomische-Surveillance-Service
 * %%
 * Copyright (C) 2025 - 2026 gematik GmbH
 * %%
 * Licensed under the EUPL, Version 1.2 or - as soon they will be approved by the
 * European Commission – subsequent versions of the EUPL (the "Licence").
 * You may not use this work except in compliance with the Licence.
 *
 * You find a copy of the Licence in the "Licence" file or at
 * https://joinup.ec.europa.eu/collection/eupl/eupl-text-eupl-12
 *
 * Unless required by applicable law or agreed to in writing,
 * software distributed under the Licence is distributed on an "AS IS" basis,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either expressed or implied.
 * In case of changes by gematik find details in the "Readme" file.
 *
 * See the Licence for the specific language governing permissions and limitations under the Licence.
 *
 * *******
 *
 * For additional notes and disclaimer from gematik and in case of changes by gematik,
 * find details in the "Readme" file.
 * #L%
 */

import static de.gematik.demis.igs.service.service.validation.FastAValidator.DOUBLE_HEADER_ERROR_MESSAGE;
import static de.gematik.demis.igs.service.service.validation.FastAValidator.INVALID_CHAR_ERROR_MSG;
import static de.gematik.demis.igs.service.service.validation.FastAValidator.INVALID_FASTA_CONFIG_ERROR_MSG;
import static de.gematik.demis.igs.service.service.validation.FastAValidator.INVALID_FASTA_TO_LONG_MSG;
import static de.gematik.demis.igs.service.service.validation.FastAValidator.INVALID_FASTA_TO_MANY_N;
import static de.gematik.demis.igs.service.service.validation.FastAValidator.INVALID_FASTA_TO_SHORT_MSG;
import static de.gematik.demis.igs.service.service.validation.FastAValidator.LAST_LINE_HEADER_ERROR_MSG;
import static de.gematik.demis.igs.service.service.validation.FastAValidator.MISSING_PATHOGEN_CODE_ERROR_MSG;
import static de.gematik.demis.igs.service.service.validation.FastAValidator.NO_EMPTY_LINE_ALLOWED_ERROR_MSG;
import static de.gematik.demis.igs.service.service.validation.FastAValidator.PATHOGEN_KEYWORD;
import static java.lang.String.format;
import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertThrows;

import de.gematik.demis.igs.service.exception.IgsServiceException;
import de.gematik.demis.igs.service.service.validation.FastAValidationSpecifications.FastAConfig;
import java.io.BufferedReader;
import java.io.ByteArrayInputStream;
import java.io.InputStreamReader;
import java.util.List;
import java.util.stream.Stream;
import lombok.SneakyThrows;
import org.apache.commons.lang3.StringUtils;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.MethodSource;

class FastAValidatorTest {

  private static final String PATHOGEN_NAME_1 = "asdf";
  private static final String PATHOGEN_NAME_2 = "qwer";
  private static final FastAValidationSpecifications specifications =
      FastAValidationSpecifications.builder()
          .fastAConfigs(
              List.of(
                  new FastAConfig(PATHOGEN_NAME_1, 100, 11, 0.1),
                  new FastAConfig(PATHOGEN_NAME_2, 10, 2, 0.5)))
          .build();
  private FastAValidator underTest = new FastAValidator(specifications, false);
  private FastAValidator underTestFastAOnly = new FastAValidator(specifications, true);

  private static BufferedReader createBufferedReader(String s) {
    return new BufferedReader(new InputStreamReader(new ByteArrayInputStream(s.getBytes())));
  }

  @Nested
  class ValidationFastA {

    @Test
    @SneakyThrows
    void shouldValidateSuccessfully() {
      String firstLine = ">HeresomeComment with spaces";
      try (BufferedReader br = createBufferedReader("AAAA\nAAAA\nAAAA\nAAAA\n>AnotherHeader\nA")) {
        assertDoesNotThrow(() -> underTest.validate(firstLine, br));
      }
    }

    @Test
    @SneakyThrows
    void shouldValidateSuccessfullyWithWithespaceAtTheEnd() {
      String firstLine = ">HeresomeComment with spaces";
      try (BufferedReader br =
          createBufferedReader("AAAA\nAAAA\nAAAA\nAAAA\n>AnotherHeader\nA\n\n ")) {
        assertDoesNotThrow(() -> underTest.validate(firstLine, br));
      }
    }

    @Test
    @SneakyThrows
    void shouldThrowExceptionIfEmptyLineInBetween() {
      String firstLine = ">HeresomeComment with spaces";
      try (BufferedReader br =
          createBufferedReader("AAAA\nAAAA\nAAAA\nAAAA\n\n>AnotherHeader\nA\n\n ")) {
        IgsServiceException ex =
            assertThrows(IgsServiceException.class, () -> underTest.validate(firstLine, br));
        assertThat(ex.getMessage()).contains(NO_EMPTY_LINE_ALLOWED_ERROR_MSG.formatted(7));
      }
    }

    @Test
    @SneakyThrows
    void shouldThrowExceptionIfTwoFollowingHeader() {
      String firstLine = ">HeresomeComment with spaces";
      try (BufferedReader br =
          createBufferedReader("AAAA\nAAAA\nAAAA\nAAAA\n>Header\n>AnotherHeader")) {
        IgsServiceException ex =
            assertThrows(IgsServiceException.class, () -> underTest.validate(firstLine, br));
        assertThat(ex.getMessage()).contains(DOUBLE_HEADER_ERROR_MESSAGE);
      }
    }

    @Test
    @SneakyThrows
    void shouldThrowExceptionIfEndsWithHeader() {
      String firstLine = ">HeresomeComment with spaces";
      try (BufferedReader br = createBufferedReader("AAAA\nAAAA\nAAAA\nAAAA\n>Header")) {
        IgsServiceException ex =
            assertThrows(IgsServiceException.class, () -> underTest.validate(firstLine, br));
        assertThat(ex.getMessage()).contains(LAST_LINE_HEADER_ERROR_MSG);
      }
    }

    @ParameterizedTest
    @SneakyThrows
    @CsvSource({"X", "a", "(", ",", "!", "1", "9"})
    void shouldThrowExceptionIfInvalidCharInSequence(String invalidChar) {
      String firstLine = ">HeresomeComment with spaces";
      try (BufferedReader br =
          createBufferedReader(format("AAAA\nA%sAA\nAAAA\nAAAA", invalidChar))) {
        IgsServiceException ex =
            assertThrows(IgsServiceException.class, () -> underTest.validate(firstLine, br));
        assertThat(ex.getMessage()).contains(format(INVALID_CHAR_ERROR_MSG, "sequence", 3));
      }
    }

    @SneakyThrows
    @ParameterizedTest(name = "{0}")
    @CsvSource({"€", "†", "ä", "Ü", "ö"})
    void shouldThrowExceptionIfInvalidCharInHeader(String invalidChar) {
      String firstLine = format(">HeresomeComment %swith spaces", invalidChar);
      try (BufferedReader br = createBufferedReader("AAAA\nAAA\nAAAA\nAAAA")) {
        IgsServiceException ex =
            assertThrows(IgsServiceException.class, () -> underTest.validate(firstLine, br));
        assertThat(ex.getMessage()).contains(format(INVALID_CHAR_ERROR_MSG, "header", 1));
      }
    }

    @Test
    @SneakyThrows
    void shouldThrowExceptionIfOnlyHeader() {
      String firstLine = ">HeresomeComment with spaces";
      try (BufferedReader br = createBufferedReader("")) {
        IgsServiceException ex =
            assertThrows(IgsServiceException.class, () -> underTest.validate(firstLine, br));
        assertThat(ex.getMessage()).contains(LAST_LINE_HEADER_ERROR_MSG);
      }
    }
  }

  @Nested
  class StrictValidationFastA {

    private static String createHeader(String pathogen) {
      return createHeader(pathogen, "");
    }

    private static String createHeader(String pathogen, String prefix) {
      return createHeader(pathogen, prefix, "");
    }

    private static String createHeader(String pathogen, String prefix, String suffix) {
      if (StringUtils.isBlank(pathogen)) {
        return ">someHeader";
      }
      return format(">%s%s%s%s", prefix, PATHOGEN_KEYWORD, pathogen, suffix);
    }

    static Stream<Arguments> positiveExamples() {
      return Stream.of(
          Arguments.of(
              "PathogenOneLineMinLentgh",
              createHeader(PATHOGEN_NAME_2),
              createBufferedReader("AA")),
          Arguments.of(
              "PathogenAtTheEndOfHeader",
              createHeader(PATHOGEN_NAME_2, "Here can go what whant "),
              createBufferedReader("AA")),
          Arguments.of(
              "PathogenInTheMiddleOfHeader",
              createHeader(PATHOGEN_NAME_2, "Here can go what whan t", " and more"),
              createBufferedReader("AA")),
          Arguments.of(
              "PathogenOneLineMaxLentgh",
              createHeader(PATHOGEN_NAME_2),
              createBufferedReader("AAAAAAAAAA")),
          Arguments.of(
              "PathogenOneLineMaxNPercentage",
              createHeader(PATHOGEN_NAME_2),
              createBufferedReader("AAAAANNNNN")),
          Arguments.of(
              "SecondHeaderWithoutPathogen",
              createHeader(PATHOGEN_NAME_2),
              createBufferedReader(
                  "AA\nNN\nAA\n" + createHeader("Hier koennte ihre Werbung stehen") + "\nNN\nAA")),
          Arguments.of(
              "PathogenMultiBlockNPercentage",
              createHeader(PATHOGEN_NAME_2),
              createBufferedReader("NN\nAA\nAA\n" + createHeader(PATHOGEN_NAME_1) + "\nNN\nNA")),
          Arguments.of(
              "PathogenMultiLineMinLentgh",
              createHeader(PATHOGEN_NAME_1),
              createBufferedReader("AA\nAA\nAA\nAA\nAA\nA")),
          Arguments.of(
              "PathogenMultiBlockMinLentgh",
              createHeader(PATHOGEN_NAME_1),
              createBufferedReader("AA\nAA\nAA\n" + createHeader(PATHOGEN_NAME_1) + "\nAA\nAA\nA")),
          Arguments.of(
              "PathogenDoesNotChangePathogenDefinition",
              createHeader(PATHOGEN_NAME_1),
              createBufferedReader(
                  "AA\nAA\nAA\n" + createHeader(PATHOGEN_NAME_2) + "\nAA\nAA\nA")));
    }

    static Stream<Arguments> negativeExamples() {
      return Stream.of(
          Arguments.of(
              "PathogenToShort",
              ">pathogen=qer",
              createBufferedReader("AAAA\nAAA\nAAAA\nAAAAAA"),
              INVALID_FASTA_CONFIG_ERROR_MSG),
          Arguments.of(
              "PathogenContainsSpace",
              ">pathogen=q er",
              createBufferedReader("AAAA\nAAA\nAAAA\nAAAAAA"),
              INVALID_FASTA_CONFIG_ERROR_MSG),
          Arguments.of(
              "NotTwoHeaders",
              createHeader(PATHOGEN_NAME_2),
              createBufferedReader(
                  "AAAA\n" + createHeader(PATHOGEN_NAME_2) + "\n" + createHeader(PATHOGEN_NAME_2)),
              DOUBLE_HEADER_ERROR_MESSAGE),
          Arguments.of(
              "PathogenOneLineMinLentgh",
              createHeader(PATHOGEN_NAME_2),
              createBufferedReader("A"),
              INVALID_FASTA_TO_SHORT_MSG.formatted(PATHOGEN_NAME_2, 2, 1)),
          Arguments.of(
              "PathogenAtTheEndOfHeader",
              createHeader(PATHOGEN_NAME_2, "Here can go what whant"),
              createBufferedReader("A"),
              INVALID_FASTA_TO_SHORT_MSG.formatted(PATHOGEN_NAME_2, 2, 1)),
          Arguments.of(
              "PathogenInTheMiddleOfHeader",
              createHeader(PATHOGEN_NAME_2, "Here can go what whant", "and more"),
              createBufferedReader("A"),
              INVALID_FASTA_TO_SHORT_MSG.formatted(PATHOGEN_NAME_2, 2, 1)),
          Arguments.of(
              "PathogenOneLineMaxLentgh",
              createHeader(PATHOGEN_NAME_2),
              createBufferedReader("AAAAAAAAAAA"),
              INVALID_FASTA_TO_LONG_MSG.formatted(PATHOGEN_NAME_2, 10, 11)),
          Arguments.of(
              "PathogenOneLineMaxNPercentage",
              createHeader(PATHOGEN_NAME_2),
              createBufferedReader("AAAANNNNNN"),
              INVALID_FASTA_TO_MANY_N.formatted(PATHOGEN_NAME_2, 50.0, 60.0)),
          Arguments.of(
              "PathogenMultiBlockNPercentage",
              createHeader(PATHOGEN_NAME_2),
              createBufferedReader("AA\nNN\nNN\n" + createHeader(PATHOGEN_NAME_2) + "\nNN\nAA"),
              INVALID_FASTA_TO_MANY_N.formatted(PATHOGEN_NAME_2, 50.0, 60.0)),
          Arguments.of(
              "PathogenMultiLineMinLentgh",
              createHeader(PATHOGEN_NAME_1),
              createBufferedReader("AA\nAA\nAA\nAA\nA\nA"),
              INVALID_FASTA_TO_SHORT_MSG.formatted(PATHOGEN_NAME_1, 11, 10)),
          Arguments.of(
              "PathogenMultiBlockMinLentgh",
              createHeader(PATHOGEN_NAME_1),
              createBufferedReader("AA\nAA\nAA\n" + createHeader(PATHOGEN_NAME_1) + "\nAA\nAA"),
              INVALID_FASTA_TO_SHORT_MSG.formatted(PATHOGEN_NAME_1, 11, 10)),
          Arguments.of(
              "PathogenDoesNotChangePathogenDefinition",
              createHeader(PATHOGEN_NAME_2),
              createBufferedReader("AA\nAA\nAA\n" + createHeader(PATHOGEN_NAME_1) + "\nAA\nAA\nA"),
              INVALID_FASTA_TO_LONG_MSG.formatted(PATHOGEN_NAME_2, 10, 11)));
    }

    @SneakyThrows
    @MethodSource("positiveExamples")
    @ParameterizedTest(name = "{0}")
    void shouldThrowNoException(String testName, String firstLine, BufferedReader br) {
      assertDoesNotThrow(() -> underTest.validate(firstLine, br));
    }

    @SneakyThrows
    @MethodSource("positiveExamples")
    @ParameterizedTest(name = "{0}")
    void shouldThrowNoExceptionWithFastAOnly(String testName, String firstLine, BufferedReader br) {
      assertDoesNotThrow(() -> underTestFastAOnly.validate(firstLine, br));
    }

    @SneakyThrows
    @MethodSource("negativeExamples")
    @ParameterizedTest(name = "{0}")
    void shouldThrowExceptionIfInvalidPathogenFilesDelivered(
        String testName, String firstLine, BufferedReader br, String expectedErrorMessage) {
      Exception exception = assertThrows(Exception.class, () -> underTest.validate(firstLine, br));
      assertThat(exception.getMessage()).isEqualTo(expectedErrorMessage);
    }

    @SneakyThrows
    @MethodSource("negativeExamples")
    @ParameterizedTest(name = "{0}")
    void shouldThrowExceptionWithFastAOnly(
        String testName, String firstLine, BufferedReader br, String expectedErrorMessage) {
      Exception exception =
          assertThrows(Exception.class, () -> underTestFastAOnly.validate(firstLine, br));
      assertThat(exception.getMessage()).isEqualTo(expectedErrorMessage);
    }

    @Test
    @SneakyThrows
    void shouldThrowExceptionIfFastASenderWithoutPathogen() {
      String firstLine = ">HeresomeComment with spaces";
      try (BufferedReader br = createBufferedReader("AAAA\nAAAA\nAAAA\nAAAA")) {
        IgsServiceException ex =
            assertThrows(
                IgsServiceException.class, () -> underTestFastAOnly.validate(firstLine, br));
        assertThat(ex.getMessage()).isEqualTo(MISSING_PATHOGEN_CODE_ERROR_MSG);
      }
    }
  }
}
