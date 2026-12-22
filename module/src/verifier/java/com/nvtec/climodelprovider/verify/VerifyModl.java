package com.nvtec.climodelprovider.verify;

import java.lang.reflect.Method;
import java.security.cert.Certificate;
import java.security.cert.CertificateFactory;
import java.security.cert.X509Certificate;
import java.util.zip.ZipFile;

/** Runs the installed gateway's own module-signature check on a .modl and fails when it would be refused. */
public final class VerifyModl {
    private VerifyModl() {
    }

    public static void main(String[] args) throws Exception {
        boolean expectRefused = args.length > 1 && "--expect-refused".equals(args[1]);
        try (ZipFile zip = new ZipFile(args[0])) {
            Class<?> util = Class.forName("com.inductiveautomation.ignition.gateway.modules.ModuleUtil");
            Method verify = util.getDeclaredMethod("verifyModuleSignatures", ZipFile.class);
            verify.setAccessible(true);
            boolean ok;
            try {
                ok = (Boolean) verify.invoke(null, zip);
            } catch (java.lang.reflect.InvocationTargetException e) {
                ok = false;
            }
            if (expectRefused) {
                if (ok) {
                    System.err.println("Control check failed: the verifier accepted an UNSIGNED module");
                    System.exit(1);
                }
                System.out.println("Control check: Ignition's verifier refuses the unsigned copy, as it should");
                return;
            }
            CertificateFactory cf = CertificateFactory.getInstance("X.509");
            Certificate cert = cf.generateCertificates(zip.getInputStream(zip.getEntry("certificates.p7b")))
                    .iterator().next();
            // What the gateway's install page shows: Ignition's own ModuleCertificate reads the names.
            Class<?> mc = Class.forName("com.inductiveautomation.ignition.gateway.modules.ModuleCertificate");
            Object info = mc.getMethod("from", X509Certificate.class).invoke(null, cert);
            String subject = (String) mc.getMethod("subjectName").invoke(info);
            String issuer = (String) mc.getMethod("issuerName").invoke(info);
            StringBuilder ascii = new StringBuilder();
            for (char ch : ("signed by '" + subject + "', issued by '" + issuer + "'").toCharArray()) {
                ascii.append(ch < 128 ? String.valueOf(ch) : String.format("\\u%04x", (int) ch));
            }
            String who = ascii.toString();
            if (!ok) {
                System.err.println("Ignition's verifier REFUSED the module signature (" + who + ")");
                System.exit(1);
            }
            System.out.println("Ignition's verifier accepted the module signature (" + who + ")");
        }
    }
}
