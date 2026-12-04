package de.gematik.demis.igs.service.api;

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

import static de.gematik.demis.igs.service.api.NotificationController.FHIR_BUNDLE_BASE;
import static de.gematik.demis.igs.service.parser.FhirParser.deserializeResource;
import static de.gematik.demis.igs.service.parser.FhirParser.serializeResource;
import static de.gematik.demis.igs.service.utils.RequestHeaderProvider.HEADER_FHIR_PACKAGE_VERSION;
import static java.nio.charset.StandardCharsets.UTF_8;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.groups.Tuple.tuple;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.http.MediaType.APPLICATION_JSON;
import static org.springframework.http.MediaType.APPLICATION_XML;
import static org.springframework.http.MediaType.APPLICATION_XML_VALUE;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import static util.BaseUtil.PATH_TO_IGS_NOTIFICATION;

import de.gematik.demis.igs.service.service.fhirstorage.FhirStorageWriterClient;
import de.gematik.demis.igs.service.service.storage.S3StorageService;
import de.gematik.demis.igs.service.service.validation.ValidationServiceClient;
import feign.Request;
import feign.Response;
import java.util.List;
import lombok.SneakyThrows;
import org.hl7.fhir.instance.model.api.IBaseHasExtensions;
import org.hl7.fhir.r4.model.BooleanType;
import org.hl7.fhir.r4.model.Bundle;
import org.hl7.fhir.r4.model.Bundle.BundleEntryComponent;
import org.hl7.fhir.r4.model.CodeableConcept;
import org.hl7.fhir.r4.model.Coding;
import org.hl7.fhir.r4.model.Device;
import org.hl7.fhir.r4.model.Extension;
import org.hl7.fhir.r4.model.MolecularSequence;
import org.hl7.fhir.r4.model.OperationOutcome;
import org.hl7.fhir.r4.model.OperationOutcome.IssueSeverity;
import org.hl7.fhir.r4.model.OperationOutcome.IssueType;
import org.hl7.fhir.r4.model.OperationOutcome.OperationOutcomeIssueComponent;
import org.hl7.fhir.r4.model.Parameters;
import org.hl7.fhir.r4.model.Patient;
import org.hl7.fhir.r4.model.Reference;
import org.hl7.fhir.r4.model.Resource;
import org.hl7.fhir.r4.model.StringType;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.ResponseEntity;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import util.BaseUtil;

/**
 * Unexpected extensions reported by the validation service are removed before the bundle is sent to
 * the FSW. The extensions are added to the standard IGS notification within the test cases.
 */
@SpringBootTest(properties = {"igs.demis.external-url=https://ingress.local"})
@AutoConfigureMockMvc
@TestPropertySource(
    properties = {
      "FEATURE_FLAG_DELETE_UNEXPECTED_EXTENSIONS_ENABLED=true",
      "FEATURE_FLAG_ERROR_ON_EXTENSION_PROCESSING_ENABLED=true"
    })
class UnexpectedExtensionIT {

  private static final BaseUtil baseUtil = new BaseUtil();

  private static final String FIRST_DOCUMENT_ID = "ecd3f1f0-b6b6-46e0-b721-2d9869ab8195";
  private static final String SECOND_DOCUMENT_ID = "fde4g2g1-b6b6-46e0-b721-2d9869ab8195";

  private static final String REMOVED_PATIENT_URL = "https://example.org/unexpected-patient";
  private static final String KEPT_PATIENT_URL = "https://example.org/allowed-patient";
  private static final String REMOVED_SEQUENCE_URL = "https://example.org/unexpected-sequence";
  private static final String REMOVED_PRIMITIVE_URL = "https://example.org/unexpected-name";
  private static final String KEPT_PRIMITIVE_URL = "https://example.org/allowed-name";
  private static final String REMOVED_CHOICE_URL = "https://example.org/unexpected-value";
  private static final String KEPT_CHOICE_URL = "https://example.org/allowed-value";
  private static final String UNRESOLVABLE_LOCATION = "Bundle.entry[9999].resource.extension[0]";

  private static final String VALIDATION_MESSAGE_ID_SYSTEM =
      "http://hl7.org/fhir/java-core-messageId";
  private static final String UNEXPECTED_EXTENSION_MESSAGE_ID = "Unexpected_Extension";

  @Autowired MockMvc mockMvc;
  @MockitoBean private ValidationServiceClient validationClient;
  @MockitoBean private FhirStorageWriterClient fhirStorageWriterClient;
  @MockitoBean private S3StorageService s3StorageService;

  private static void addExtensions(final IBaseHasExtensions element, final String... urls) {
    for (final String url : urls) {
      final var extension = element.addExtension();
      extension.setUrl(url);
      extension.setValue(new StringType("value"));
    }
  }

  private static <T extends Resource> int indexOfFirst(final Bundle bundle, final Class<T> type) {
    final List<BundleEntryComponent> entries = bundle.getEntry();
    for (int i = 0; i < entries.size(); i++) {
      if (type.isInstance(entries.get(i).getResource())) {
        return i;
      }
    }
    throw new IllegalStateException("No entry of type " + type.getSimpleName());
  }

  private static <T extends Resource> T entryResource(
      final Bundle bundle, final int index, final Class<T> type) {
    return type.cast(bundle.getEntry().get(index).getResource());
  }

  private static int addDevice(final Bundle bundle, final String fullUrl, final String id) {
    final Device device = new Device();
    device.setId(id);
    final int index = bundle.getEntry().size();
    bundle.addEntry().setFullUrl(fullUrl).setResource(device);
    return index;
  }

  private static void assertThatNoResourceWasRemovedFromBundle(
      final ProcessingResult result, final Bundle inputBundle) {
    assertThat(fullUrls(result.bundle())).containsAll(fullUrls(inputBundle));
  }

  private static void assertRemovedExtensionsSummary(
      final OperationOutcome outcome, final int removedCount) {
    assertThat(outcome.getIssue())
        .extracting(
            OperationOutcomeIssueComponent::getSeverity,
            OperationOutcomeIssueComponent::getCode,
            OperationOutcomeIssueComponent::getDiagnostics)
        .containsOnlyOnce(
            tuple(
                IssueSeverity.WARNING,
                IssueType.INFORMATIONAL,
                "%d unerwartete Extension(s) wurden entfernt".formatted(removedCount)));
  }

  private static void assertRemovedResourceWarning(
      final OperationOutcome outcome, final String fullUrl, final int entryIndex) {
    assertThat(outcome.getIssue())
        .extracting(
            OperationOutcomeIssueComponent::getSeverity,
            OperationOutcomeIssueComponent::getCode,
            OperationOutcomeIssueComponent::getDiagnostics,
            issue -> issue.getLocation().stream().map(StringType::getValue).toList())
        .containsOnlyOnce(
            tuple(
                IssueSeverity.WARNING,
                IssueType.INFORMATIONAL,
                "Resource '%s' wurde aus dem Bundle entfernt, da sie nicht mehr referenziert wird."
                    .formatted(fullUrl),
                List.of("Bundle.entry[%d]".formatted(entryIndex))));
  }

  private static List<String> fullUrls(final Bundle bundle) {
    return bundle.getEntry().stream().map(BundleEntryComponent::getFullUrl).toList();
  }

  @SneakyThrows
  private static Bundle loadDefaultBundle() {
    // the notification file wraps the bundle in a Parameters resource
    final Parameters parameters =
        deserializeResource(
            baseUtil.readFileToString(PATH_TO_IGS_NOTIFICATION), APPLICATION_XML, Parameters.class);
    return (Bundle) parameters.getParameterFirstRep().getResource();
  }

  private static Response createResponse(final int status, final String content) {
    return Response.builder()
        .status(status)
        .body(content, UTF_8)
        .request(mock(Request.class))
        .build();
  }

  @BeforeEach
  void init() {
    when(fhirStorageWriterClient.sendNotification(anyString()))
        .thenReturn(ResponseEntity.ok().build());
    when(s3StorageService.getMetadata(FIRST_DOCUMENT_ID))
        .thenReturn(baseUtil.determineMetadataForValid());
    when(s3StorageService.getMetadata(SECOND_DOCUMENT_ID))
        .thenReturn(baseUtil.determineMetadataForValid());
  }

  /**
   * Adds unexpected and allowed extensions to the example bundle and mocks the validation service
   * to report the unexpected ones.
   */
  private Bundle createBundleWithUnexpectedExtensionsAndMockValidationOutput() {
    final Bundle bundle = loadDefaultBundle();
    final int patientIndex = indexOfFirst(bundle, Patient.class);
    final int sequenceIndex = indexOfFirst(bundle, MolecularSequence.class);

    final Patient patient = entryResource(bundle, patientIndex, Patient.class);
    addExtensions(patient, REMOVED_PATIENT_URL, KEPT_PATIENT_URL);
    final String patientExtensionLocation =
        "Bundle.entry[%d].resource.extension[0]".formatted(patientIndex);

    addExtensions(patient.getBirthDateElement(), REMOVED_PRIMITIVE_URL, KEPT_PRIMITIVE_URL);
    final String birthDateExtensionLocation =
        "Bundle.entry[%d].resource.birthDate.extension[0]".formatted(patientIndex);

    patient.setMultipleBirth(new BooleanType(false));
    addExtensions(patient.getMultipleBirthBooleanType(), REMOVED_CHOICE_URL, KEPT_CHOICE_URL);
    // choice types are reported in a non FHIRPath conformant way
    final String multipleBirthExtensionLocation =
        "Bundle.entry[%d].resource.multipleBirth[x].extension[0]".formatted(patientIndex);

    final MolecularSequence sequence =
        entryResource(bundle, sequenceIndex, MolecularSequence.class);
    final int sequenceExtensionIndex = sequence.getExtension().size();
    addExtensions(sequence, REMOVED_SEQUENCE_URL);
    // location path can contain the resource type/id as comment
    final String sequenceExtensionLocation =
        "Bundle.entry[%d].resource/*MolecularSequence/%s*/.extension[%d]"
            .formatted(sequenceIndex, sequence.getIdElement().getIdPart(), sequenceExtensionIndex);

    mockValidationWithUnexpectedExtensions(
        patientExtensionLocation,
        sequenceExtensionLocation,
        birthDateExtensionLocation,
        multipleBirthExtensionLocation);

    return bundle;
  }

  @Test
  void shouldRemoveReportedUnexpectedExtensionsBeforeSendingToFsw() throws Exception {
    final ProcessingResult result =
        executeTest(createBundleWithUnexpectedExtensionsAndMockValidationOutput());

    assertThat(result.sentJson())
        .doesNotContain(
            REMOVED_PATIENT_URL, REMOVED_SEQUENCE_URL, REMOVED_PRIMITIVE_URL, REMOVED_CHOICE_URL)
        .contains(KEPT_PATIENT_URL, KEPT_PRIMITIVE_URL, KEPT_CHOICE_URL);

    // one warning for each unexpected extension (validation outcome) and one for the removed
    // summary
    assertThat(result.outcome().getIssue())
        .filteredOn(issue -> issue.getSeverity() == IssueSeverity.WARNING)
        .hasSize(4 + 1);
    assertRemovedExtensionsSummary(result.outcome(), 4);
  }

  @Test
  void shouldRemoveResourcesOnlyReferencedByRemovedExtensionAndReportWarning() throws Exception {
    final String orphanUrl = "urn:uuid:11111111-1111-4111-8111-111111111111";
    final String keptUrl = "urn:uuid:22222222-2222-4222-8222-222222222222";
    final Bundle bundle = loadDefaultBundle();
    final int patientIndex = indexOfFirst(bundle, Patient.class);

    final int orphanIndex = addDevice(bundle, orphanUrl, "orphan-device");
    addDevice(bundle, keptUrl, "kept-device");

    final Patient patient = entryResource(bundle, patientIndex, Patient.class);
    patient.addExtension(new Extension(REMOVED_PATIENT_URL, new Reference(orphanUrl)));
    patient.addExtension(new Extension(KEPT_PATIENT_URL, new Reference(keptUrl)));

    // only the first extension is reported by VS as unexpected
    mockValidationWithUnexpectedExtensions(
        "Bundle.entry[%d].resource.extension[0]".formatted(patientIndex));

    final ProcessingResult result = executeTest(bundle);

    assertThat(result.sentJson())
        .doesNotContain(REMOVED_PATIENT_URL, orphanUrl)
        .contains(KEPT_PATIENT_URL, keptUrl);
    assertThat(fullUrls(result.bundle())).doesNotContain(orphanUrl).contains(keptUrl);

    // one warning for the removed extension (validation), one for the removed resource and one
    // summary warning about the removed extensions
    assertThat(result.outcome().getIssue())
        .filteredOn(issue -> issue.getSeverity() == IssueSeverity.WARNING)
        .hasSize(3);
    assertRemovedExtensionsSummary(result.outcome(), 1);
    assertRemovedResourceWarning(result.outcome(), orphanUrl, orphanIndex);
  }

  @Test
  @SneakyThrows
  void shouldReturn422ForUnresolvableLocation() {
    mockValidationWithUnexpectedExtensions(UNRESOLVABLE_LOCATION);

    performRequest(loadDefaultBundle())
        .andExpect(status().isUnprocessableContent())
        .andExpect(jsonPath("$.errorCode").value("EXTENSION_CLEANUP_FAILED"));

    verifyNoInteractions(fhirStorageWriterClient);
  }

  private void mockValidationWithUnexpectedExtensions(final String... locations) {
    final OperationOutcome outcome = new OperationOutcome();
    for (final String location : locations) {
      outcome
          .addIssue()
          .setSeverity(IssueSeverity.WARNING)
          .setCode(IssueType.PROCESSING)
          .setDetails(
              new CodeableConcept()
                  .addCoding(
                      new Coding()
                          .setSystem(VALIDATION_MESSAGE_ID_SYSTEM)
                          .setCode(UNEXPECTED_EXTENSION_MESSAGE_ID)))
          .addLocation(location);
    }
    when(validationClient.validateXmlBundle(anyString()))
        .thenReturn(createResponse(200, serializeResource(outcome, APPLICATION_JSON)));
  }

  /** Processes the bundle and returns the response outcome and the bundle sent to the FSW. */
  private ProcessingResult executeTest(final Bundle bundle) throws Exception {
    final MockHttpServletResponse response =
        performRequest(bundle).andExpect(status().isOk()).andReturn().getResponse();

    final Parameters parameters =
        deserializeResource(response.getContentAsString(), APPLICATION_JSON, Parameters.class);
    final OperationOutcome outcome =
        parameters.getParameter().stream()
            .map(Parameters.ParametersParameterComponent::getResource)
            .filter(OperationOutcome.class::isInstance)
            .map(OperationOutcome.class::cast)
            .findFirst()
            .orElseThrow();

    final ArgumentCaptor<String> captor = ArgumentCaptor.forClass(String.class);
    verify(fhirStorageWriterClient).sendNotification(captor.capture());
    final Bundle transaction =
        deserializeResource(captor.getValue(), APPLICATION_JSON, Bundle.class);
    return new ProcessingResult(
        outcome, (Bundle) transaction.getEntryFirstRep().getResource(), captor.getValue());
  }

  private ResultActions performRequest(final Bundle bundle) throws Exception {
    return mockMvc.perform(
        post(FHIR_BUNDLE_BASE)
            .header(HEADER_FHIR_PACKAGE_VERSION, "v5")
            .contentType(APPLICATION_XML_VALUE)
            .accept(APPLICATION_JSON)
            .content(serializeResource(bundle, APPLICATION_XML)));
  }

  private record ProcessingResult(OperationOutcome outcome, Bundle bundle, String sentJson) {}

  @Nested
  @TestPropertySource(properties = "FEATURE_FLAG_DELETE_UNEXPECTED_EXTENSIONS_ENABLED=false")
  class DeleteUnexpectedExtensionsDisabled {

    @Test
    void shouldNotRemoveAnyExtension() throws Exception {
      final Bundle inputBundle = createBundleWithUnexpectedExtensionsAndMockValidationOutput();

      final ProcessingResult result = executeTest(inputBundle);

      assertThat(result.sentJson())
          .contains(
              REMOVED_PATIENT_URL,
              KEPT_PATIENT_URL,
              REMOVED_SEQUENCE_URL,
              REMOVED_PRIMITIVE_URL,
              KEPT_PRIMITIVE_URL,
              REMOVED_CHOICE_URL,
              KEPT_CHOICE_URL);
      assertThatNoResourceWasRemovedFromBundle(result, inputBundle);
      assertThat(result.outcome().getIssue())
          .extracting(OperationOutcomeIssueComponent::getDiagnostics)
          .noneMatch(diagnostics -> diagnostics != null && diagnostics.contains("wurden entfernt"));
    }
  }

  @Nested
  @TestPropertySource(properties = "FEATURE_FLAG_ERROR_ON_EXTENSION_PROCESSING_ENABLED=false")
  class CleanupFailOnErrorDisabled {

    @Test
    void shouldIgnoreUnresolvableLocationAndContinueProcessing() throws Exception {
      final Bundle inputBundle = loadDefaultBundle();
      mockValidationWithUnexpectedExtensions(UNRESOLVABLE_LOCATION);

      final ProcessingResult result = executeTest(inputBundle);

      assertThatNoResourceWasRemovedFromBundle(result, inputBundle);
    }
  }
}
