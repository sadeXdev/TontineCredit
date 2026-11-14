package td.tontinecredit.api.service;

public interface SmsService {
    void send(String phoneNumber, String message);
}