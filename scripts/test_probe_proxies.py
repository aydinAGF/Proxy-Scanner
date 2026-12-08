import asyncio
import sys
import unittest
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parent))

import probe_proxies


class ProbeProxiesTests(unittest.TestCase):
    def test_parse_lines_all_supported_formats(self) -> None:
        raw = "\n".join(
            [
                "# comment",
                "// comment",
                "tg://proxy?server=mt1.example.com&port=443&secret=ee1234%3D%3D",
                "https://t.me/proxy?server=198.51.100.10&port=8443&secret=dddeadbeef+abc",
                "tg://socks?server=socks1.example.com&port=1080&user=alice%40mail&pass=p%40ss%21",
                "https://t.me/socks?server=198.51.100.20&port=1081",
                "socks5://bob:s3cr%25t@198.51.100.30:9050",
                "http://admin:qwerty@198.51.100.40:8080",
                "https://198.51.100.41:8443/path",
                "203.0.113.55:1080",
                "invalid line without port",
                "badhost:99999",
            ]
        )

        proxies = probe_proxies.parse_lines(raw)
        self.assertEqual(8, len(proxies))
        self.assertEqual("MTPROTO", proxies[0].proxy_type)
        self.assertEqual("ee1234==", proxies[0].secret)
        self.assertEqual("dddeadbeef+abc", proxies[1].secret)
        self.assertEqual("alice@mail", proxies[2].username)
        self.assertEqual("p@ss!", proxies[2].password)
        self.assertIsNone(proxies[3].username)
        self.assertEqual("s3cr%t", proxies[4].password)
        self.assertEqual("HTTP", proxies[5].proxy_type)
        self.assertEqual(8443, proxies[6].port)
        self.assertEqual("SOCKS5", proxies[7].proxy_type)

    def test_obfuscated2_payload_constraints(self) -> None:
        for _ in range(200):
            payload = probe_proxies.generate_obfuscated2_payload()
            self.assertEqual(64, len(payload))
            self.assertTrue(probe_proxies.is_valid_obfuscated2_header(payload))

        bad_ef = b"\xef" + b"\x01" * 63
        bad_http = b"GET " + b"\x01" * 60
        bad_zeros = b"\x01\x02\x03\x04" + b"\x00\x00\x00\x00" + b"\x01" * 56
        self.assertFalse(probe_proxies.is_valid_obfuscated2_header(bad_ef))
        self.assertFalse(probe_proxies.is_valid_obfuscated2_header(bad_http))
        self.assertFalse(probe_proxies.is_valid_obfuscated2_header(bad_zeros))

    def test_check_proxy_against_local_servers(self) -> None:
        async def run_checks() -> None:
            # 1. SOCKS5 valid server
            async def handle_socks5(reader: asyncio.StreamReader, writer: asyncio.StreamWriter) -> None:
                greeting = await reader.readexactly(3)
                if greeting[0] == 0x05:
                    writer.write(b"\x05\x00")
                    await writer.drain()
                writer.close()

            s5_srv = await asyncio.start_server(handle_socks5, "127.0.0.1", 0)
            s5_port = s5_srv.sockets[0].getsockname()[1]
            async with s5_srv:
                status, latency = await probe_proxies.check_proxy(
                    probe_proxies.ProxyEntry("127.0.0.1", s5_port, "SOCKS5"),
                    connect_timeout=1.5,
                )
            self.assertEqual("VALID", status)
            self.assertIsNotNone(latency)

            # 2. MTProto open stream -> VALID
            async def handle_mtproto_open(reader: asyncio.StreamReader, writer: asyncio.StreamWriter) -> None:
                await reader.readexactly(64)
                await asyncio.sleep(0.25)
                writer.close()

            mt_srv = await asyncio.start_server(handle_mtproto_open, "127.0.0.1", 0)
            mt_port = mt_srv.sockets[0].getsockname()[1]
            async with mt_srv:
                status, latency = await probe_proxies.check_proxy(
                    probe_proxies.ProxyEntry("127.0.0.1", mt_port, "MTPROTO", secret="dd1234"),
                    connect_timeout=1.5,
                    mtproto_read_timeout=0.15,
                )
            self.assertEqual("VALID", status)
            self.assertIsNotNone(latency)

            # 3. MTProto immediate EOF -> INVALID
            async def handle_mtproto_close(reader: asyncio.StreamReader, writer: asyncio.StreamWriter) -> None:
                await reader.readexactly(64)
                writer.close()

            mt_bad = await asyncio.start_server(handle_mtproto_close, "127.0.0.1", 0)
            mt_bad_port = mt_bad.sockets[0].getsockname()[1]
            async with mt_bad:
                status, latency = await probe_proxies.check_proxy(
                    probe_proxies.ProxyEntry("127.0.0.1", mt_bad_port, "MTPROTO", secret="dd1234"),
                    connect_timeout=1.5,
                    mtproto_read_timeout=0.3,
                )
            self.assertEqual("INVALID", status)
            self.assertIsNone(latency)

            # 4. HTTP TCP connect -> VALID
            async def handle_http(_reader: asyncio.StreamReader, writer: asyncio.StreamWriter) -> None:
                writer.close()

            http_srv = await asyncio.start_server(handle_http, "127.0.0.1", 0)
            http_port = http_srv.sockets[0].getsockname()[1]
            async with http_srv:
                status, latency = await probe_proxies.check_proxy(
                    probe_proxies.ProxyEntry("127.0.0.1", http_port, "HTTP"),
                    connect_timeout=1.5,
                )
            self.assertEqual("VALID", status)
            self.assertIsNotNone(latency)

        asyncio.run(run_checks())


if __name__ == "__main__":
    unittest.main()
