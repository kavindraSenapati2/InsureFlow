package com.insureflow.claims.web;

import com.insureflow.claims.domain.ClaimStatus;
import com.insureflow.claims.dto.ClaimDtos.ClaimResponse;
import com.insureflow.claims.dto.ClaimDtos.CreateClaimRequest;
import com.insureflow.claims.dto.ClaimDtos.UpdateClaimStatusRequest;
import com.insureflow.claims.service.ClaimService;
import com.insureflow.common.security.UserPrincipal;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import java.util.List;

@RestController
@RequestMapping("/api/claims")
public class ClaimsController {

    private final ClaimService claimService;

    public ClaimsController(ClaimService claimService) {
        this.claimService = claimService;
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public ClaimResponse submitClaim(
            @Valid @RequestBody CreateClaimRequest request,
            @AuthenticationPrincipal UserPrincipal principal,
            Authentication authentication
    ) {
        String rawToken = authentication != null && authentication.getCredentials() instanceof String s ? s : null;
        return claimService.submitClaim(request, principal, rawToken);
    }

    @GetMapping
    public List<ClaimResponse> listClaims(
            @RequestParam(required = false) ClaimStatus status,
            @AuthenticationPrincipal UserPrincipal principal
    ) {
        return claimService.listClaims(status, principal);
    }

    @GetMapping("/{id}")
    public ClaimResponse getClaim(
            @PathVariable Long id,
            @AuthenticationPrincipal UserPrincipal principal
    ) {
        return claimService.getClaim(id, principal);
    }

    @PatchMapping("/{id}/status")
    public ClaimResponse updateClaimStatus(
            @PathVariable Long id,
            @Valid @RequestBody UpdateClaimStatusRequest request,
            @AuthenticationPrincipal UserPrincipal principal
    ) {
        return claimService.updateStatus(id, request, principal);
    }
}
