module Api
  module V1
    class OrdersController < ApplicationController
      include CustomerScoped

      def index
        render json: retail.orders(username).map(&:as_json)
      end

      def show
        order = retail.order(username, request.path_parameters[:id])
        if order
          render json: order.as_json
        else
          render status: :not_found, content_type: "application/problem+json",
                 json: { type: "about:blank", title: "Order not found", status: 404 }
        end
      end

      # Business failures return 200 with success: false, per the Globalcorp API contract.
      def create
        body = request.raw_post.presence && JSON.parse(request.raw_post)
        render json: retail.place_order(username, body).as_json
      rescue JSON::ParserError
        render json: Retail::OrderResult.fail("Your cart is empty.").as_json
      end
    end
  end
end
