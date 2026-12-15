package de.gematik.demis.igs.service.service;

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

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import de.gematik.demis.igs.service.exception.ErrorCode;
import de.gematik.demis.igs.service.exception.IgsServiceException;
import de.gematik.demis.igs.service.service.contextenrichment.ContextEnrichmentService;
import de.gematik.demis.igs.service.service.fhir.FhirBundleOperationService;
import de.gematik.demis.igs.service.service.fhirstorage.FhirStorageService;
import de.gematik.demis.igs.service.service.igs.IgsTransactionIdGeneratorService;
import de.gematik.demis.igs.service.service.validation.NotificationValidatorService;
import de.gematik.demis.service.base.error.ServiceException;
import de.gematik.demis.service.base.fhir.cleanup.ExtensionCleanupService;
import de.gematik.demis.service.base.fhir.validation.ProfileTypeValidationService;
import java.util.Optional;
import java.util.function.Consumer;
import org.hl7.fhir.r4.model.Bundle;
import org.hl7.fhir.r4.model.Identifier;
import org.hl7.fhir.r4.model.OperationOutcome;
import org.hl7.fhir.r4.model.Parameters;
import org.hl7.fhir.r4.model.Parameters.ParametersParameterComponent;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Captor;
import org.mockito.InOrder;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import util.BaseUtil;

@ExtendWith(MockitoExtension.class)
class NotificationServiceTest {

  private static final String TOKEN = "token";
  private static final String TEST_TRANSACTION_ID = "TEST_TRANSACTION_ID";
  private static final MediaType MEDIA_TYPE = MediaType.APPLICATION_XML;
  private final BaseUtil testUtil = new BaseUtil();
  private final Bundle parsedBundle = testUtil.getDefaultBundle();
  private final OperationOutcome validationOutcome = new OperationOutcome();
  private final String DEFAULT_BUNDLE = testUtil.getDefaultBundleAsString();

  @Mock private FhirBundleOperationService fhirBundleOperationService;
  @Mock private IgsTransactionIdGeneratorService igsTransactionIdGeneratorService;
  @Mock private FhirStorageService fhirStorageService;
  @Mock private ContextEnrichmentService contextEnrichmentService;
  @Mock private NotificationValidatorService notificationValidatorService;
  @Mock private ExtensionCleanupService extensionCleanupService;
  @Mock private ProfileTypeValidationService profileTypeValidationService;
  @InjectMocks private NotificationService underTest;
  @Captor private ArgumentCaptor<Bundle> bundleCaptor;

  @BeforeEach
  void setUp() {
    underTest.setFeatureFlagDeleteUnexpectedExtensionsEnabled(true);
    underTest.init();
  }

  /** Stubs everything {@code process} needs up to the point where the response is built. */
  private void stubProcessingUpToResponse() {
    when(notificationValidatorService.validateFhir(DEFAULT_BUNDLE, MEDIA_TYPE))
        .thenReturn(validationOutcome);
    when(fhirBundleOperationService.parseBundleFromNotification(DEFAULT_BUNDLE, MEDIA_TYPE))
        .thenReturn(parsedBundle);
    when(igsTransactionIdGeneratorService.generateTransactionId(any()))
        .thenReturn(TEST_TRANSACTION_ID);
  }

  private void stubRelatesToComponent() {
    when(fhirBundleOperationService.getRelatesToComponentFromComposition(any()))
        .thenReturn(testUtil.defaultRelatesToComponent());
  }

  private void stubMolecularSequence() {
    when(fhirBundleOperationService.getMolecularSequence(any()))
        .thenReturn(Optional.of(testUtil.defaultMolecularSequence()));
  }

  private void stubSuccessfulProcessing() {
    stubProcessingUpToResponse();
    stubRelatesToComponent();
    stubMolecularSequence();
  }

  @Test
  void shouldSetDeliveredTransactionIdToCorrectIdentifier() {
    stubSuccessfulProcessing();

    Parameters response = underTest.process(DEFAULT_BUNDLE, MEDIA_TYPE, TOKEN);

    Optional<ParametersParameterComponent> transactionId =
        response.getParameter().stream()
            .filter(e -> e.getName().equals("transactionID"))
            .findFirst();
    assertThat(transactionId).isPresent();
    assertThat(((Identifier) transactionId.orElseThrow().getValue()).getValue())
        .isEqualTo(TEST_TRANSACTION_ID);
  }

  @Test
  void shouldThrowIgsServiceExceptionIfRelatesToComponentMissingInBundle() {
    stubProcessingUpToResponse();
    when(fhirBundleOperationService.getRelatesToComponentFromComposition(any()))
        .thenThrow(new IgsServiceException(ErrorCode.MISSING_RESOURCE, "No Composition found"));
    assertThrows(
        IgsServiceException.class, () -> underTest.process(DEFAULT_BUNDLE, MEDIA_TYPE, TOKEN));
  }

  @Test
  void shouldThrowIgsServiceExceptionIfMolecularSequenceIsMissingInBundle() {
    stubProcessingUpToResponse();
    stubRelatesToComponent();
    when(fhirBundleOperationService.getMolecularSequence(any())).thenReturn(Optional.empty());
    assertThrows(
        IgsServiceException.class, () -> underTest.process(DEFAULT_BUNDLE, MEDIA_TYPE, TOKEN));
  }

  @Test
  void shouldThrowServiceExceptionIfProfilePreCheckFails() {
    final String notification = testUtil.getDefaultBundleAsString();
    doThrow(
            new ServiceException(
                HttpStatus.UNPROCESSABLE_CONTENT,
                "PROFILE_NOT_SUPPORTED",
                "bundle profile not supported or missing (pre-check)."))
        .when(profileTypeValidationService)
        .preCheckProfile(notification);
    assertThrows(ServiceException.class, () -> underTest.process(notification, MEDIA_TYPE, TOKEN));
    verifyNoInteractions(fhirStorageService);
  }

  @Test
  void shouldThrowServiceExceptionIfProfilePostCheckFails() {
    final String notification = testUtil.getDefaultBundleAsString();
    final Bundle bundle = testUtil.getDefaultBundle();
    when(fhirBundleOperationService.parseBundleFromNotification(notification, MEDIA_TYPE))
        .thenReturn(bundle);
    doThrow(
            new ServiceException(
                HttpStatus.UNPROCESSABLE_CONTENT,
                "PROFILE_NOT_SUPPORTED",
                "bundle profile not supported (post-check)."))
        .when(profileTypeValidationService)
        .postCheckProfile(bundle);
    assertThrows(ServiceException.class, () -> underTest.process(notification, MEDIA_TYPE, TOKEN));
    verifyNoInteractions(fhirStorageService);
  }

  @Test
  void shouldProcessBundle() {
    stubSuccessfulProcessing();

    underTest.process(DEFAULT_BUNDLE, MEDIA_TYPE, TOKEN);

    verify(extensionCleanupService).cleanupUnexpectedExtensions(parsedBundle, validationOutcome);
    verify(fhirBundleOperationService).enrichNotification(parsedBundle);
    verify(contextEnrichmentService).enrichBundleWithContextInformation(parsedBundle, TOKEN);
    verify(fhirBundleOperationService)
        .enrichBundleWithTransactionId(parsedBundle, TEST_TRANSACTION_ID);
  }

  @Test
  void shouldNotDeleteUnexpectedExtensionsIfFFisFalse() {
    stubSuccessfulProcessing();

    underTest.setFeatureFlagDeleteUnexpectedExtensionsEnabled(false);
    underTest.process(DEFAULT_BUNDLE, MEDIA_TYPE, TOKEN);

    verifyNoInteractions(extensionCleanupService);
  }

  @Test
  void shouldValidateBeforeParsingAndReturnValidationOutcome() {
    stubSuccessfulProcessing();

    final Parameters response = underTest.process(DEFAULT_BUNDLE, MEDIA_TYPE, TOKEN);

    final InOrder order = inOrder(notificationValidatorService, fhirBundleOperationService);
    order.verify(notificationValidatorService).validateFhir(DEFAULT_BUNDLE, MEDIA_TYPE);
    order
        .verify(fhirBundleOperationService)
        .parseBundleFromNotification(DEFAULT_BUNDLE, MEDIA_TYPE);
    assertThat(response.getParameter())
        .map(Parameters.ParametersParameterComponent::getResource)
        .filteredOn(OperationOutcome.class::isInstance)
        .singleElement()
        .isSameAs(validationOutcome);
  }

  @Test
  void shouldSendProcessedBundleToFhirStorage() {
    stubSuccessfulProcessing();

    underTest.process(DEFAULT_BUNDLE, MEDIA_TYPE, TOKEN);

    verify(fhirStorageService).sendNotificationToFhirStorage(bundleCaptor.capture());
    assertThat(bundleCaptor.getValue()).isSameAs(parsedBundle);
  }

  @Test
  void shouldStoreBundleOnlyAfterAllEdits() {
    stubSuccessfulProcessing();

    underTest.process(DEFAULT_BUNDLE, MEDIA_TYPE, TOKEN);

    // the order among the enrichments is irrelevant, but each must happen before storage
    verifyCalledBeforeStorage(
        extensionCleanupService,
        mock -> mock.cleanupUnexpectedExtensions(parsedBundle, validationOutcome));
    verifyCalledBeforeStorage(
        fhirBundleOperationService, mock -> mock.enrichNotification(parsedBundle));
    verifyCalledBeforeStorage(
        contextEnrichmentService,
        mock -> mock.enrichBundleWithContextInformation(parsedBundle, TOKEN));
    verifyCalledBeforeStorage(
        fhirBundleOperationService,
        mock -> mock.enrichBundleWithTransactionId(parsedBundle, TEST_TRANSACTION_ID));
  }

  @Test
  void shouldCleanupUnexpectedExtensionsBeforeAllOtherEdits() {
    stubSuccessfulProcessing();

    underTest.process(DEFAULT_BUNDLE, MEDIA_TYPE, TOKEN);

    verifyCleanupCalledBefore(
        fhirBundleOperationService, mock -> mock.enrichNotification(parsedBundle));
    verifyCleanupCalledBefore(
        contextEnrichmentService,
        mock -> mock.enrichBundleWithContextInformation(parsedBundle, TOKEN));
    verifyCleanupCalledBefore(
        fhirBundleOperationService,
        mock -> mock.enrichBundleWithTransactionId(parsedBundle, TEST_TRANSACTION_ID));
  }

  private <T> void verifyCleanupCalledBefore(final T mock, final Consumer<T> call) {
    final InOrder order = inOrder(extensionCleanupService, mock);
    order
        .verify(extensionCleanupService)
        .cleanupUnexpectedExtensions(parsedBundle, validationOutcome);
    call.accept(order.verify(mock));
  }

  private <T> void verifyCalledBeforeStorage(final T mock, final Consumer<T> call) {
    final InOrder order = inOrder(mock, fhirStorageService);
    call.accept(order.verify(mock));
    order.verify(fhirStorageService).sendNotificationToFhirStorage(parsedBundle);
  }
}
