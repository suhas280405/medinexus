package com.mediway.backend.secure;

import com.mediway.backend.account.AccountPrincipal;
import com.mediway.backend.controller.SimplePayPalController;
import com.mediway.backend.entity.Payment;
import com.mediway.backend.repository.*;
import java.lang.reflect.Type;
import java.util.Map;
import org.springframework.core.MethodParameter;
import org.springframework.http.HttpInputMessage;
import org.springframework.http.converter.HttpMessageConverter;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.bind.annotation.ControllerAdvice;
import org.springframework.web.servlet.mvc.method.annotation.RequestBodyAdviceAdapter;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.http.HttpStatus;

@ControllerAdvice
public class BillingOwnership extends RequestBodyAdviceAdapter {
    private final PaymentRepository payments;private final AccessPolicy access;
    public BillingOwnership(PaymentRepository payments,AccessPolicy access){this.payments=payments;this.access=access;}
    @Override public boolean supports(MethodParameter parameter,Type type,Class<? extends HttpMessageConverter<?>> converter) {
        return parameter.getContainingClass()==SimplePayPalController.class;
    }
    @Override @SuppressWarnings("unchecked") public Object afterBodyRead(Object body,HttpInputMessage message,MethodParameter parameter,Type type,Class<? extends HttpMessageConverter<?>> converter) {
        var p=(AccountPrincipal)SecurityContextHolder.getContext().getAuthentication().getPrincipal();
        Map<String,Object> request=(Map<String,Object>)body;
        if (parameter.getMethod().getName().equals("createPayment")) {
            var appointment=access.appointment(p,Long.valueOf(String.valueOf(request.get("appointmentId"))));
            access.require(appointment.getPatientId().equals(p.profileId()));
            request.put("amount",500); // The current consultation fee is a fixed server-side price.
        } else {
            String reference=String.valueOf(request.get(parameter.getMethod().getName().equals("executePaymentByToken")?"token":"paymentId"));
            Payment payment;
            if (parameter.getMethod().getName().equals("executePaymentByToken")) {
                String providerId=reference.startsWith("EC-")?reference.substring(3):reference;
                payment=payments.findAll().stream().filter(x -> providerId.equals(x.getPaypalPaymentId())).findFirst().orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
            } else {
                try {payment=payments.findById(Long.valueOf(reference)).orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));}
                catch (NumberFormatException e) {payment=payments.findAll().stream().filter(x -> reference.equals(x.getPaypalPaymentId())).findFirst().orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));}
            }
            access.require(payment.getUserId().equals(p.profileId()));
            access.appointment(p,payment.getAppointmentId());
        }
        return request;
    }
}
