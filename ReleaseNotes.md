<div style="text-align:right"><img src="https://raw.githubusercontent.com/gematik/gematik.github.io/master/Gematik_Logo_Flag_With_Background.png" width="250" height="47" alt="gematik GmbH Logo"/> <br/> </div> <br/>

# Release Notes IGS-Service

## Release 1.7.1
- changed FastA Only validation to consider the whole file for rules instead of checking each block separately
- Extended validation for profile type 

## Release 1.7.0
- Updated minor/patch versions of dependencies
- Downgraded dependencies for software.amazon.awssdk:* and ignored upgrades on renovate
- Upgraded spring-parent to 4.1.20
- Valid Document Reference URL's must contain versions now
- updated docker base image to gematik1/osadl-alpine-openjdk25-jre:1.1.4
- removed unexpected extensions from bundles (if `FEATURE_FLAG_DELETE_UNEXPECTED_EXTENSIONS_ENABLED` is true)
  - resources left orphaned by the removal are removed as well
  - on error, processing is aborted with HTTP 422 (if `FEATURE_FLAG_ERROR_ON_EXTENSION_PROCESSING_ENABLED` is true)

## Release 1.6.1
- Replaced pod anti-affinity with topology spread constraints for pod distribution
- arranged jvm options and resource limits
- fixed handling of falsy custom environment variables (false, 0) in helm chart
- added feature flag for S3 credential source and update secret handling
- adaptations for profile version v5.0.1 in particular with regard to DEMIS participant ID and the transaction ID
- Added test for lifecycle configuration and switched integration tests to SeaweedFS
- added pathogen code logging
- added vex documents
- removed default DEMIS participant ID in order to force the user to provide a valid DEMIS participant ID in the configuration
- updated docker base image to gematik1/osadl-alpine-openjdk25-jre:1.0.8
- changed IT-Tests from minio to SeaweedFS
- updated minor/patch versions of dependencies
- metadata of s3 objects is read case insensitively
- metadata headers are now matched case-insensitively when read from object storage, preserving the original casing from the stored metadata
- Updated minor/patch versions of dependencies

## Release 1.5.0
- arranged jvm options and resource limits
- optimized custom environment variables handling in helm chart
- updated docker base image to gematik1/osadl-alpine-openjdk25-jre:1.0.5
- upgraded to spring boot 4
- updated secret handling to use secret volume mounts

## Release 1.4.0
- updated base image and updated from Java 21 to Java 25
- updated garbage collector to G1GC
- removed Feature-Flag FEATURE_FLAG_NEW_API_ENDPOINTS
- activated header propagation
- Reading header values which are relevant for routing has been adapted to support new header based routing. Backwards compatibility is ensured. 
- Bugfix concerning the message type when invoking the validation service

## Release 1.3.3
- Removed istio helm chart
- Removed feature-flag NEW_API_ENDPOINTS

## Release 1.3.2
- Updated dependencies
- Sequence data up to 2GB now allowed
- Adjust requested resources

## Release 1.3.1
- Location header for document reference now contains the versioned endpoint
- Removed unneeded external storage certificate property

## Release 1.3.0
- add feature flag FEATURE_FLAG_NEW_API_ENDPOINTS for header propagation of x-fhir-api-version and fhirProfile to validation-service
- add new versioned API endpoints
- Added the `jackson-dataformat-xml` dependency to enable XML serialization of IGSServiceExceptions

## Release 1.2.2
- Updated dependencies
- Updated Readme license disclaimer
- Updated Readme concerning configuration of retention periods
- remove all NCAPI references

## Release 1.2.0
- Extended validation for fastA
- Updated ospo-resources for adding additional notes and disclaimer
- setting new ressources in helm chart
- setting new timeouts and retries in helm chart
- change base chart to istio hostnames
- updating dependencies

## Release 1.1.0 (18.02.2025)
- First official GitHub-Release