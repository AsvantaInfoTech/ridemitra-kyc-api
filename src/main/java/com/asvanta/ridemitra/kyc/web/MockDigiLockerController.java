package com.asvanta.ridemitra.kyc.web;

import com.asvanta.ridemitra.kyc.provider.MockKycProvider;
import org.springframework.boot.autoconfigure.condition.ConditionalOnExpression;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** Stands in for the DigiLocker consent screen. Exists only in mock mode. */
@RestController
@ConditionalOnExpression("'${kyc.mode:mock}'.equalsIgnoreCase('mock')")
@RequestMapping(value = "/mock/digilocker/{verificationId:RM_[a-f0-9]{32}}", produces = MediaType.TEXT_HTML_VALUE)
public class MockDigiLockerController {

    private final MockKycProvider provider;

    public MockDigiLockerController(MockKycProvider provider) {
        this.provider = provider;
    }

    @GetMapping
    public String consent(@PathVariable String verificationId) {
        String action = "/mock/digilocker/" + verificationId;
        return Pages.page("Test DigiLocker",
                "<p>Mock mode. No real documents are used.</p>"
                        + "<form method=\"post\" action=\"" + action + "?approve=true\">"
                        + "<button>Approve</button></form>"
                        + "<form method=\"post\" action=\"" + action + "?approve=false\">"
                        + "<button>Deny</button></form>");
    }

    @PostMapping
    public String decide(@PathVariable String verificationId, @RequestParam boolean approve) {
        provider.decide(verificationId, approve);
        return Pages.page(approve ? "Approved" : "Denied", "<p>Go back to the RideMitra app.</p>");
    }
}
