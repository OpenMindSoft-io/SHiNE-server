package server.archive.registration;

import server.archive.TurboDataItemUploader;
import blockchain.Ans104DataItem;

/** Отдельный транспорт регистрации. Публикация не является пользовательским AddBlock. */
public final class FreeRegistrationPublisher {
    private final FreeRegistrationIssuer issuer;
    private final TurboDataItemUploader uploader;
    private final VerifiedFreeRegistrationImporter importer;

    public FreeRegistrationPublisher(FreeRegistrationIssuer issuer, TurboDataItemUploader uploader,
                                     VerifiedFreeRegistrationImporter importer) {
        this.issuer = java.util.Objects.requireNonNull(issuer);
        this.uploader = java.util.Objects.requireNonNull(uploader);
        this.importer = java.util.Objects.requireNonNull(importer);
    }
    /** Для повтора ПОСЛЕ потери ACK передавайте точно те же signedBytes. */
    public VerifiedFreeRegistrationImporter.ImportResult publishSigned(byte[] signedBytes) throws Exception {
        Ans104DataItem parsed = new Ans104DataItem(signedBytes);
        importer.validateForUpload(signedBytes); // строго до HTTP/Turbo списания кредитов
        // Импорт на этой точке вызовет полную проверку обеих подписей и namespace
        // ПОСЛЕ успешного ACK Turbo, а не до окончательного подтверждения Arweave.
        TurboDataItemUploader.UploadResult acknowledged = uploader.upload(signedBytes, parsed.id32());
        String expectedId = java.util.Base64.getUrlEncoder().withoutPadding().encodeToString(parsed.id32());
        if (!expectedId.equals(acknowledged.dataItemId()))
            throw new IllegalStateException("Unexpected Turbo DataItem id");
        return importer.importSigned(signedBytes, VerifiedFreeRegistrationImporter.Provenance.TURBO_ACCEPTED);
    }
}
