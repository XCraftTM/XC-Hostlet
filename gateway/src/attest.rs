//! Android Key Attestation: is this key in real secure hardware, and was it made by our app?
//! https://developer.android.com/privacy-and-security/security-key-attestation

use sha2::{Digest, Sha256};
use x509_parser::prelude::*;

/// SHA-256 of the public keys (SubjectPublicKeyInfo) of Google's hardware attestation roots:
/// the RSA root (serial f92009e853b6b045) and the ECDSA root "Key Attestation CA1" (2025).
const GOOGLE_ROOTS: [&str; 2] = [
    "feb2ea7551ee316ed4bb443c8293b884dbfdea40b603ee3e4f4a897e4580fbae",
    "3ee44512a1af2beb39c889490c60ea3f82e43f5d5a5532f5ab9419f676cd07ec",
];

/// OID of the attestation extension, 1.3.6.1.4.1.11129.2.1.17, DER-encoded content.
const KEY_DESCRIPTION_OID: &str = "1.3.6.1.4.1.11129.2.1.17";
const TAG_ROOT_OF_TRUST: u32 = 704;
const TAG_ATTESTATION_APPLICATION_ID: u32 = 709;

pub struct AppIdentity {
    pub package: String,
    /// Allowed SHA-256 digests of the app's signing certificate (hex, lowercase).
    pub digests: Vec<String>,
}

/// Verifies an ECDSA P-256 / SHA-256 signature (ASN.1) made with the key in `spki`.
pub fn verify_signature(spki: &[u8], message: &[u8], sig: &[u8]) -> Result<(), String> {
    let (_, info) = SubjectPublicKeyInfo::from_der(spki).map_err(|_| "key")?;
    ring::signature::UnparsedPublicKey::new(&ring::signature::ECDSA_P256_SHA256_ASN1, &info.subject_public_key.data)
        .verify(message, sig)
        .map_err(|_| "signature".to_string())
}

/// One DER element: (class, tag number, content, rest).
fn tlv(data: &[u8]) -> Option<(u8, u32, &[u8], &[u8])> {
    let first = *data.first()?;
    let class = first >> 6;
    let mut pos = 1;
    let mut tag = (first & 0x1f) as u32;
    if tag == 0x1f {
        tag = 0;
        loop {
            let b = *data.get(pos)?;
            pos += 1;
            tag = (tag << 7) | (b & 0x7f) as u32;
            if b & 0x80 == 0 {
                break;
            }
        }
    }
    let l = *data.get(pos)?;
    pos += 1;
    let len = if l & 0x80 == 0 {
        l as usize
    } else {
        let n = (l & 0x7f) as usize;
        if n == 0 || n > 4 {
            return None;
        }
        let mut len = 0usize;
        for _ in 0..n {
            len = (len << 8) | *data.get(pos)? as usize;
            pos += 1;
        }
        len
    };
    let content = data.get(pos..pos + len)?;
    Some((class, tag, content, &data[pos + len..]))
}

/// The children of a constructed element.
fn children(mut data: &[u8]) -> Vec<(u8, u32, &[u8])> {
    let mut out = Vec::new();
    while let Some((class, tag, content, rest)) = tlv(data) {
        out.push((class, tag, content));
        data = rest;
    }
    out
}

fn small_int(content: &[u8]) -> u32 {
    content.iter().fold(0u32, |a, b| (a << 8) | *b as u32)
}

/// Checks the chain and the attestation; returns a short description for the log.
pub fn verify_chain(chain: &[Vec<u8>], spki: &[u8], app: &AppIdentity) -> Result<String, String> {
    if chain.len() < 2 || chain.len() > 10 {
        return Err("chain length".into());
    }
    let certs: Vec<X509Certificate> = chain
        .iter()
        .map(|der| X509Certificate::from_der(der).map(|(_, c)| c))
        .collect::<Result<_, _>>()
        .map_err(|_| "certificate parse")?;

    // Every certificate is valid right now and signed by the next one; the last one is one of Google's roots.
    for cert in &certs {
        if !cert.validity().is_valid() {
            return Err("certificate expired or not yet valid".into());
        }
    }
    for pair in certs.windows(2) {
        pair[0].verify_signature(Some(pair[1].public_key())).map_err(|_| "chain signature")?;
    }
    let root = certs.last().ok_or("empty")?;
    let root_hash = hex::encode(Sha256::digest(root.public_key().raw));
    if !GOOGLE_ROOTS.contains(&root_hash.as_str()) {
        return Err("not rooted in Google's hardware attestation key (emulator or software key)".into());
    }
    root.verify_signature(None).map_err(|_| "root signature")?;

    let leaf = &certs[0];
    if leaf.public_key().raw != spki {
        return Err("key mismatch".into());
    }
    // The attestation extension sits in the certificate closest to the key that has one.
    let ext = certs
        .iter()
        .find_map(|c| c.extensions().iter().find(|e| e.oid.to_id_string() == KEY_DESCRIPTION_OID))
        .ok_or("no attestation extension")?;
    let (_, _, description, _) = tlv(ext.value).ok_or("attestation parse")?;
    let fields = children(description);
    if fields.len() < 8 {
        return Err("attestation fields".into());
    }
    let security_level = small_int(fields[1].2);
    if security_level < 1 {
        return Err("software-only key (not real secure hardware)".into());
    }

    // attestationApplicationId: in the software-enforced list, wrapped in an OCTET STRING.
    let software = children(fields[6].2);
    let app_id = software.iter().find(|(class, tag, _)| *class == 2 && *tag == TAG_ATTESTATION_APPLICATION_ID).ok_or("no application id")?;
    let (_, _, octets, _) = tlv(app_id.2).ok_or("application id")?;
    let (_, _, app_seq, _) = tlv(octets).ok_or("application id")?;
    let parts = children(app_seq);
    if parts.len() < 2 {
        return Err("application id".into());
    }
    let package_ok = children(parts[0].2).iter().any(|(_, _, info)| {
        children(info).first().is_some_and(|(_, _, name)| *name == app.package.as_bytes())
    });
    if !package_ok {
        return Err("not the XC Hostlet app".into());
    }
    let digest_ok = children(parts[1].2).iter().any(|(_, _, d)| app.digests.contains(&hex::encode(d)));
    if !digest_ok {
        return Err("app signature does not match (modified or unofficial build)".into());
    }

    // Informational: is the bootloader locked? (Unlocked devices are allowed.)
    let tee = children(fields[7].2);
    let locked = tee.iter().find(|(class, tag, _)| *class == 2 && *tag == TAG_ROOT_OF_TRUST)
        .and_then(|(_, _, c)| tlv(c))
        .map(|(_, _, seq, _)| children(seq))
        .and_then(|f| f.get(1).map(|(_, _, b)| b.first().copied().unwrap_or(0) != 0));
    Ok(format!(
        "{}{}",
        if security_level >= 2 { "StrongBox" } else { "TEE" },
        match locked { Some(true) => ", locked", Some(false) => ", unlocked bootloader", None => "" },
    ))
}

#[cfg(test)]
mod tests {
    use super::{AppIdentity, children, small_int, tlv, verify_chain};

    #[test]
    fn der_tlv_parses_short_and_long_tags() {
        // Universal INTEGER 1 (0x02 0x01 0x05) + context-specific tag 709 (0xbf 0x85 0x45 0x02 "hi")
        let data = [0x02, 0x01, 0x05, 0xbf, 0x85, 0x45, 0x02, b'h', b'i'];
        let items = children(&data);
        assert_eq!(items.len(), 2);
        assert_eq!(items[0], (0, 2, &[0x05][..]));
        assert_eq!(small_int(items[0].2), 5);
        assert_eq!(items[1], (2, 709, &b"hi"[..]));
        assert!(tlv(&[0x02, 0x05, 0x00]).is_none());
    }

    #[test]
    fn verify_chain_rejects_short_or_corrupt_chains() {
        let app = AppIdentity { package: "dev.xcrafttm.hostlet".into(), digests: vec!["00".into()] };
        assert_eq!(verify_chain(&[], &[], &app).unwrap_err(), "chain length");
        assert_eq!(verify_chain(&[vec![1]], &[], &app).unwrap_err(), "chain length");
        assert_eq!(verify_chain(&[vec![1], vec![2]], &[], &app).unwrap_err(), "certificate parse");
    }
}
