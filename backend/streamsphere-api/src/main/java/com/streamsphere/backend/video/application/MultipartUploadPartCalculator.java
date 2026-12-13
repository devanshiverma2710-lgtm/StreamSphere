package com.streamsphere.backend.video.application;

import org.springframework.http.HttpStatus;

final class MultipartUploadPartCalculator {

    static final long MIN_PART_SIZE_BYTES = 5L * 1024L * 1024L; // S3 5 MiB minimum non-final part size
    static final int MAX_PART_COUNT = 10_000;

    private MultipartUploadPartCalculator() {
    }

    static PartPlan calculatePartPlan(long fileSizeBytes, long configuredPartSizeBytes) {
        if (fileSizeBytes <= 0) {
            throw new VideoUploadException(
                    HttpStatus.BAD_REQUEST,
                    "INVALID_FILE_SIZE",
                    "File size must be strictly positive"
            );
        }

        long basePartSize = Math.max(MIN_PART_SIZE_BYTES, configuredPartSizeBytes);
        long minPartSizeForLimit = ceilDiv(fileSizeBytes, MAX_PART_COUNT);
        long effectivePartSize = Math.max(basePartSize, minPartSizeForLimit);
        long count = ceilDiv(fileSizeBytes, effectivePartSize);

        if (count < 1 || count > MAX_PART_COUNT) {
            throw new VideoUploadException(
                    HttpStatus.BAD_REQUEST,
                    "INVALID_FILE_SIZE",
                    "Calculated multipart part count exceeds supported S3 maximum of " + MAX_PART_COUNT
            );
        }

        return new PartPlan(effectivePartSize, Math.toIntExact(count));
    }

    static long expectedPartLengthBytes(
            int partNumber,
            long expectedFileSizeBytes,
            long partSizeBytes,
            int expectedPartCount
    ) {
        if (partNumber < 1 || partNumber > expectedPartCount) {
            throw new VideoUploadException(
                    HttpStatus.BAD_REQUEST,
                    "INVALID_PART_NUMBER",
                    "Part number " + partNumber + " must be between 1 and " + expectedPartCount
            );
        }
        if (partNumber < expectedPartCount) {
            return partSizeBytes;
        }
        long consumedByPriorParts = ((long) expectedPartCount - 1L) * partSizeBytes;
        long finalPartSize = expectedFileSizeBytes - consumedByPriorParts;
        if (finalPartSize <= 0 || finalPartSize > partSizeBytes) {
            throw new IllegalStateException("Inconsistent multipart final part calculation");
        }
        return finalPartSize;
    }

    /**
     * Normalizes optional surrounding double quotes and outer whitespace solely for comparing
     * browser-supplied ETags against S3 ListParts ETags. Never alters character case because
     * ETags are opaque identifiers.
     */
    static String normalizeETagForComparison(String rawETag) {
        if (rawETag == null) {
            return null;
        }
        String trimmed = rawETag.trim();
        if (trimmed.length() >= 2 && trimmed.startsWith("\"") && trimmed.endsWith("\"")) {
            trimmed = trimmed.substring(1, trimmed.length() - 1).trim();
        }
        return trimmed.isEmpty() ? null : trimmed;
    }

    private static long ceilDiv(long numerator, long denominator) {
        return (numerator + denominator - 1L) / denominator;
    }

    record PartPlan(long partSizeBytes, int expectedPartCount) {
    }
}
