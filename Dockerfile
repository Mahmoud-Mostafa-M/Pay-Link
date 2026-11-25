# PayLink - application image

# TODO: Use a different image for final project
FROM alpine:latest

WORKDIR /srv

# Placeholder page so the empty application starts and answers on port 8000
# RUN echo "PayLink is running (empty application)" > index.html

# TODO: copy the source code or any related files here
# TODO: build the binary here
# TODO: better to have a non-root user
# TODO: EXPOSE a port number

RUN echo "Test..."

# TODO: Placeholder start command: the JDK's built-in web server (no source code needed)
CMD ["sleep", "5"]
