FROM python:3.13-alpine
WORKDIR /servers
COPY *.py ./
ARG BILLER
ENV BILLER=${BILLER}
EXPOSE 8101 8102 8103
CMD ["sh", "-c", "python3 /servers/$BILLER.py"]
