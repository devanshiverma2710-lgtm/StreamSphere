package com.streamsphere.backend.video.application;

/**
 * Storage port decoupling the video domain/application layer from AWS SDK v2 types.
 */
public interface S3StoragePort {

    PresignedUploadResult generatePresignedPutUrl(PresignPutCommand command);

    StoredObjectMetadata headObject(String bucket, String key);

    void deleteObject(String bucket, String key);

    default StoredObjectMetadata downloadToFile(DownloadObjectCommand command) {
        throw new UnsupportedOperationException("S3 file download is not implemented");
    }

    default StoredObjectMetadata uploadFile(UploadFileCommand command) {
        throw new UnsupportedOperationException("S3 file upload is not implemented");
    }

    default String initiateMultipartUpload(InitiateMultipartCommand command) {
        throw new UnsupportedOperationException("Multipart upload will be implemented in a subsequent step");
    }

    default PresignedUploadResult generatePresignedPartUrl(PresignPartCommand command) {
        throw new UnsupportedOperationException("Multipart upload will be implemented in a subsequent step");
    }

    default ListPartsResult listParts(String bucket, String key, String uploadId) {
        throw new UnsupportedOperationException("Multipart upload will be implemented in a subsequent step");
    }

    default void completeMultipartUpload(CompleteMultipartCommand command) {
        throw new UnsupportedOperationException("Multipart upload will be implemented in a subsequent step");
    }

    default void abortMultipartUpload(AbortMultipartCommand command) {
        throw new UnsupportedOperationException("Multipart upload will be implemented in a subsequent step");
    }
}
