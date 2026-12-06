"""Request body size limit that also covers chunked uploads.

The old check read only the `Content-Length` header, so a request sent with `Transfer-Encoding: chunked`
(no such header) skipped it and Pydantic would read the whole body into memory. Here the bytes are
counted as they arrive and the request is cut off as soon as the limit is crossed.

Written as a plain ASGI middleware (not BaseHTTPMiddleware) so it can wrap `receive`.
Routes in `exempt` (blob / backup uploads) stream to disk and are bounded by their declared size instead.
"""
import json
import re

from starlette.types import ASGIApp, Message, Receive, Scope, Send

_BODY = json.dumps({"code": "validation", "message": "Слишком большой запрос"}, ensure_ascii=False).encode()


class _TooLarge(Exception):
    pass


class BodyLimitMiddleware:
    def __init__(self, app: ASGIApp, *, max_bytes: int, exempt_method: str, exempt_path: re.Pattern[str]) -> None:
        self.app, self.max_bytes = app, max_bytes
        self.exempt_method, self.exempt_path = exempt_method, exempt_path

    async def _reject(self, send: Send) -> None:
        await send({"type": "http.response.start", "status": 413,
                    "headers": [(b"content-type", b"application/json"), (b"content-length", str(len(_BODY)).encode()),
                                (b"connection", b"close")]})
        await send({"type": "http.response.body", "body": _BODY})

    async def __call__(self, scope: Scope, receive: Receive, send: Send) -> None:
        if scope["type"] != "http" or (scope["method"] == self.exempt_method and self.exempt_path.match(scope["path"])):
            await self.app(scope, receive, send)
            return

        for name, value in scope["headers"]:
            if name == b"content-length":
                if value.isdigit() and int(value) > self.max_bytes:  # cheap early exit
                    await self._reject(send)
                    return
                break

        seen = 0

        async def counting_receive() -> Message:
            nonlocal seen
            message = await receive()
            if message["type"] == "http.request":
                seen += len(message.get("body", b""))
                if seen > self.max_bytes:
                    raise _TooLarge
            return message

        started = False

        async def tracking_send(message: Message) -> None:
            nonlocal started
            if message["type"] == "http.response.start":
                started = True
            await send(message)

        try:
            await self.app(scope, counting_receive, tracking_send)
        except _TooLarge:
            if not started:
                await self._reject(send)
            # else: the response is already on its way, nothing sensible left to send
