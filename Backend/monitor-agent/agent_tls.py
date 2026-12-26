"""
HTTPS checks for the monitor agent.

Python on Windows trusts whatever is in the Windows certificate store. That can
include old, expired certificates, which makes a valid site fail with
"certificate has expired" even though browsers open it. The certifi package has
an up-to-date list of trusted certificates, so the agent uses only that list.
Certificates are still fully checked.
"""

import os
import ssl


def https_context():
    """Context for urlopen, or None for Python's default (certifi missing, or SSL_CERT_FILE set)."""
    if os.environ.get("SSL_CERT_FILE"):
        return None
    try:
        import certifi
    except ImportError:
        return None
    return ssl.create_default_context(cafile=certifi.where())
