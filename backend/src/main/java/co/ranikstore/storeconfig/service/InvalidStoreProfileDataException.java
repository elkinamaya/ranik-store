package co.ranikstore.storeconfig.service;

public class InvalidStoreProfileDataException extends RuntimeException {
    public InvalidStoreProfileDataException(String message) {
        super(message);
    }
}
