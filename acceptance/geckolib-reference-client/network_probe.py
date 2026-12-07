# Minosoft
# Copyright (C) 2026 Jacob Repp
#
# This program is free software: you can redistribute it and/or modify it under
# the terms of the GNU General Public License as published by the Free Software
# Foundation, either version 3 of the License, or (at your option) any later version.
#
# This program is distributed in the hope that it will be useful, but WITHOUT
# ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS
# FOR A PARTICULAR PURPOSE. See the GNU General Public License for details.
#
# You should have received a copy of the GNU General Public License along with
# this program. If not, see <https://www.gnu.org/licenses/>.
#
# This software is not affiliated with Mojang AB, the original developer of Minecraft.
"""Bounded Minecraft Java status probe for the disposable loopback fixture."""
import hashlib
import json
import socket


def varint(value):
    if not 0 <= value <= 0x7fffffff:
        raise ValueError('Invalid VarInt')
    result = bytearray()
    while value > 127:
        result.append((value & 127) | 128)
        value >>= 7
    result.append(value)
    return bytes(result)


def read_varint(connection):
    result = 0
    for shift in range(0, 35, 7):
        chunk = connection.recv(1)
        if not chunk:
            raise ValueError('Truncated status response')
        result |= (chunk[0] & 127) << shift
        if not chunk[0] & 128:
            return result
    raise ValueError('Oversized status VarInt')


def status(port):
    if not 1 <= port <= 65535:
        raise ValueError('Invalid status port')
    host = b'127.0.0.1'
    handshake = b'\x00' + varint(765) + varint(len(host)) + host + port.to_bytes(2, 'big') + b'\x01'
    with socket.create_connection(('127.0.0.1', port), timeout=5) as connection:
        connection.settimeout(5)
        connection.sendall(varint(len(handshake)) + handshake + b'\x01\x00')
        length = read_varint(connection)
        packet = read_varint(connection)
        size = read_varint(connection)
        if not 2 <= length <= 65536 or packet != 0 or not 1 <= size <= length or length != 1 + len(varint(size)) + size:
            raise ValueError('Invalid status response header')
        raw = bytearray()
        while len(raw) < size:
            chunk = connection.recv(size - len(raw))
            if not chunk:
                raise ValueError('Truncated status response body')
            raw.extend(chunk)
    result = json.loads(raw)
    if not isinstance(result, dict) or not isinstance(result.get('version'), dict) or result['version'].get('protocol') != 765:
        raise ValueError('Unexpected Minecraft status response')
    return {'port': port, 'protocol': 765, 'version': result['version'].get('name'),
            'response': raw.decode('utf-8'), 'responseSha256': hashlib.sha256(raw).hexdigest()}
