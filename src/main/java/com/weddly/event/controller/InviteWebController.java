package com.weddly.event.controller;

import com.weddly.event.service.GuestRegistrationService;
import com.weddly.event.service.GuestRegistrationService.PublicInvitationView;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.ResponseBody;
import org.springframework.web.util.HtmlUtils;

@Controller
public class InviteWebController {

    private final GuestRegistrationService registrationService;

    public InviteWebController(GuestRegistrationService registrationService) {
        this.registrationService = registrationService;
    }

    @GetMapping(value = "/invite/{token}", produces = MediaType.TEXT_HTML_VALUE)
    @ResponseBody
    public String invitationLandingPage(@PathVariable String token) {
        PublicInvitationView view = registrationService.getPublicInvitation(token);
        String safeToken = HtmlUtils.htmlEscape(token);
        String safeTitle = HtmlUtils.htmlEscape(view.title());
        String safeCouple = HtmlUtils.htmlEscape(view.partnerOne() + " & " + view.partnerTwo());
        String safeVenue = HtmlUtils.htmlEscape(view.venue() + ", " + view.city());
        String safeWelcome = HtmlUtils.htmlEscape(view.welcomeNote() != null ? view.welcomeNote() : "");
        String safeCover = HtmlUtils.htmlEscape(view.coverImageUrl() != null ? view.coverImageUrl() : "");
        boolean requiresCode = view.accessMode().name().equals("INVITATION_CODE");

        return """
                <!DOCTYPE html>
                <html lang="en">
                <head>
                  <meta charset="UTF-8" />
                  <meta name="viewport" content="width=device-width, initial-scale=1.0" />
                  <title>%s • Weddly Invitation</title>
                  <style>
                    :root { --burgundy:#8B3A50; --gold:#D6B779; --ivory:#FAF8F4; --charcoal:#292929; }
                    body { margin:0; font-family:-apple-system,BlinkMacSystemFont,'Segoe UI',sans-serif; background:var(--ivory); color:var(--charcoal); }
                    .wrap { max-width:480px; margin:0 auto; padding:20px 16px 40px; }
                    .hero { border-radius:20px; overflow:hidden; background:var(--burgundy); color:#fff; box-shadow:0 12px 28px rgba(139,58,80,.18); }
                    .hero img { width:100%%; height:210px; object-fit:cover; display:block; }
                    .hero-body { padding:20px; }
                    .badge { display:inline-block; background:var(--gold); color:#fff; padding:4px 10px; border-radius:999px; font-size:11px; font-weight:700; letter-spacing:.6px; }
                    h1 { margin:10px 0 6px; font-size:26px; }
                    .card { background:#fff; border-radius:18px; padding:20px; margin-top:16px; border:1px solid #E6DDD2; }
                    label { display:block; font-size:13px; font-weight:600; margin:12px 0 6px; }
                    input { width:100%%; box-sizing:border-box; padding:12px; border:1px solid #E6DDD2; border-radius:12px; font-size:15px; }
                    button { width:100%%; margin-top:16px; padding:14px; border:0; border-radius:12px; background:var(--burgundy); color:#fff; font-size:15px; font-weight:600; cursor:pointer; }
                    button.secondary { background:#fff; color:var(--burgundy); border:1.5px solid var(--burgundy); }
                    .msg { margin-top:12px; font-size:13px; padding:10px; border-radius:10px; display:none; }
                    .msg.ok { display:block; background:#E4F2EC; color:#39866A; }
                    .msg.err { display:block; background:#FAE6E6; color:#B33A3A; }
                  </style>
                </head>
                <body>
                  <div class="wrap">
                    <div class="hero">
                      %s
                      <div class="hero-body">
                        <span class="badge">WEDDLY INVITATION</span>
                        <h1>%s</h1>
                        <div>%s</div>
                        <p style="opacity:.9;font-size:14px;margin-top:8px;">%s</p>
                      </div>
                    </div>
                    <div class="card">
                      <h2 style="margin:0 0 6px;font-size:18px;">Guest Self-Registration</h2>
                      <p style="margin:0;color:#645C5E;font-size:13px;">Verify your mobile number via OTP to join %s.</p>
                      <label>Full Name</label>
                      <input id="name" type="text" placeholder="Your full name" />
                      <label>Mobile Number</label>
                      <input id="phone" type="tel" placeholder="+91 98201 44510" />
                      <label>Email (Optional)</label>
                      <input id="email" type="email" placeholder="you@example.com" />
                      %s
                      <button class="secondary" type="button" onclick="sendOtp()">Send OTP</button>
                      <label>Verification OTP</label>
                      <input id="otp" type="text" placeholder="6-digit OTP" />
                      <button type="button" onclick="completeReg()">Verify &amp; Join Wedding</button>
                      <div id="statusMsg" class="msg"></div>
                    </div>
                  </div>
                  <script>
                    const token = '%s';
                    function showMsg(text, ok) {
                      const el = document.getElementById('statusMsg');
                      el.textContent = text;
                      el.className = 'msg ' + (ok ? 'ok' : 'err');
                    }
                    async function sendOtp() {
                      const phone = document.getElementById('phone').value;
                      const codeEl = document.getElementById('inviteCode');
                      const res = await fetch('/api/v1/public/invitations/' + token + '/otp/request', {
                        method: 'POST', headers: {'Content-Type':'application/json'},
                        body: JSON.stringify({ phone, inviteCode: codeEl ? codeEl.value : null })
                      });
                      const json = await res.json();
                      showMsg(json.message || (json.success ? 'OTP sent!' : 'Failed to send OTP'), json.success);
                    }
                    async function completeReg() {
                      const fullName = document.getElementById('name').value;
                      const phone = document.getElementById('phone').value;
                      const email = document.getElementById('email').value;
                      const otpCode = document.getElementById('otp').value;
                      const codeEl = document.getElementById('inviteCode');
                      const res = await fetch('/api/v1/public/invitations/' + token + '/register', {
                        method: 'POST', headers: {'Content-Type':'application/json'},
                        body: JSON.stringify({ fullName, phone, email: email || null, otpCode, inviteCode: codeEl ? codeEl.value : null, plusOnes: 0 })
                      });
                      const json = await res.json();
                      showMsg(json.data?.message || json.message || 'Registration complete', json.success);
                    }
                  </script>
                </body>
                </html>
                """.formatted(
                safeTitle,
                safeCover.isBlank() ? "" : "<img src=\"" + safeCover + "\" alt=\"Wedding Cover\" />",
                safeCouple,
                safeVenue,
                safeWelcome,
                safeTitle,
                requiresCode ? "<label>Wedding Invitation Code</label><input id=\"inviteCode\" type=\"text\" placeholder=\"Enter shared code\" />" : "",
                safeToken
        );
    }
}
